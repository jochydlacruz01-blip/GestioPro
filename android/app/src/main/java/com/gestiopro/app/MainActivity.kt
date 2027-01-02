package com.gestiopro.app

import android.os.Bundle
import com.google.mlkit.vision.codescanner.GmsBarcodeScanning
import android.util.Log
import android.net.Uri
import android.app.Activity
import android.graphics.Paint
import android.graphics.BitmapFactory
import android.graphics.pdf.PdfDocument
import androidx.activity.ComponentActivity
import androidx.room.withTransaction
import android.app.KeyguardManager
import android.content.Intent
import android.provider.Settings
import androidx.activity.compose.setContent
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.core.content.FileProvider
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.Image
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.saveable.listSaver
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.gestiopro.app.data.local.*
import com.gestiopro.app.domain.SalesForecast
import com.gestiopro.app.domain.Money
import com.gestiopro.app.domain.CurrencyAmount
import com.gestiopro.app.domain.ExchangeRate
import com.gestiopro.app.domain.forecastNextMonthFromHistory
import com.gestiopro.app.domain.forecastReplenishment
import com.gestiopro.app.domain.calculateInventoryHealth
import com.gestiopro.app.domain.calculateInventoryAvailabilityPercent
import com.gestiopro.app.domain.isBelowReorderPoint
import com.gestiopro.app.domain.isOutOfStock
import com.gestiopro.app.domain.calculateNetCashFlowCents
import com.gestiopro.app.domain.calculateOperatingResultCents
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.math.BigDecimal
import java.math.RoundingMode
import java.text.NumberFormat
import java.time.LocalDateTime
import java.time.LocalDate
import java.time.YearMonth
import java.util.Locale
import java.util.Currency
import java.util.UUID

private val Navy = Color(0xFF030817)
private val Panel = Color(0xFF101B3A)
private val Blue = Color(0xFF16D9FF)
private val Gold = Color(0xFFFFA62B)
private val Muted = Color(0xFFAFC7E8)
private val Green = Color(0xFF25E69A)
private val Red = Color(0xFFFF526D)
private const val HISTORY_PAGE_SIZE = 25
private const val LEDGER_PAGE_SIZE = 50

internal fun <T> historyPage(items: List<T>, pageIndex: Int, pageSize: Int = LEDGER_PAGE_SIZE): List<T> {
    require(pageIndex >= 0) { "El número de página no puede ser negativo." }
    require(pageSize > 0) { "El tamaño de página debe ser mayor que cero." }
    val offset = Math.multiplyExact(pageIndex, pageSize)
    return items.drop(offset).take(pageSize)
}

internal fun findProductByBarcode(products: List<ProductEntity>, scannedCode: String): ProductEntity? {
    val normalizedCode = scannedCode.trim()
    if (normalizedCode.isEmpty()) return null
    return products.firstOrNull { it.active && it.sku.trim().equals(normalizedCode, ignoreCase = true) }
}

internal fun findProductWithSku(products: List<ProductEntity>, scannedCode: String): ProductEntity? {
    val normalizedCode = scannedCode.trim()
    if (normalizedCode.isEmpty()) return null
    return products.firstOrNull { it.sku.trim().equals(normalizedCode, ignoreCase = true) }
}

internal fun generateUniqueProductSku(products: List<ProductEntity>): String {
    val existingSkus = products.map { it.sku.trim().uppercase(Locale.ROOT) }.toSet()
    var candidate: String
    do {
        candidate = "PS-" + UUID.randomUUID().toString().take(8).uppercase(Locale.ROOT)
    } while (candidate in existingSkus)
    return candidate
}

internal fun shouldShowWelcomeIntro(welcomeAlreadySeen: Boolean, businessName: String): Boolean =
    !welcomeAlreadySeen && businessName.isBlank()


private enum class Section { HOME, CUSTOMERS, PRODUCTS, SERVICES, AGENDA, SUPPLIERS, SALES, PURCHASES, RETURNS, PURCHASE_RETURNS, RECEIVABLES, PAYABLES, EXPENSES, CASH_FLOW, REPORTS, PRODUCTION, BUSINESS_PROFILE, HELP }

internal data class MainActivityRetainedState(
    val unlocked: Boolean,
    val authenticationInProgress: Boolean,
    val database: GestionProDatabase? = null
)

class MainActivity : ComponentActivity() {
    private var unlockedState: androidx.compose.runtime.MutableState<Boolean>? = null
    private var databaseState: androidx.compose.runtime.MutableState<GestionProDatabase?>? = null
    private var authenticationInProgress: Boolean = false
    private var deviceSecureState: androidx.compose.runtime.MutableState<Boolean>? = null
    // Android's system document/photo picker temporarily backgrounds this Activity.
    // Keep the authenticated Compose tree alive until the external Activity Result callback returns.
    private var externalSystemPickerInProgress: Boolean = false

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        ProductPhotoSharing.recoverInterruptedRestore(applicationContext)
        val retainedState = lastCustomNonConfigurationInstance as? MainActivityRetainedState
        authenticationInProgress = retainedState?.authenticationInProgress ?: false
        val retainedUnlocked = retainedState?.unlocked ?: false
        val keyguard = getSystemService(KEYGUARD_SERVICE) as KeyguardManager
        setContent {
            // Retain authentication only across configuration changes. A process restart starts locked.
            val unlocked = remember { mutableStateOf(retainedUnlocked) }
            val deviceSecure = remember { mutableStateOf(keyguard.isDeviceSecure) }
            val deviceAuthLauncher = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
                authenticationInProgress = false
                unlocked.value = result.resultCode == Activity.RESULT_OK
            }
            val databaseHolder = remember { mutableStateOf(retainedState?.database) }
            var database by databaseHolder
            var databaseLoadError by remember { mutableStateOf<String?>(null) }
            var databaseRetry by remember { mutableIntStateOf(0) }
            var pendingRestoreNotice by remember { mutableStateOf<String?>(null) }
            var pendingRestoreNoticeIsError by remember { mutableStateOf(false) }
            androidx.compose.runtime.SideEffect {
                unlockedState = unlocked
                deviceSecureState = deviceSecure
                databaseState = databaseHolder
            }
            LaunchedEffect(unlocked.value, deviceSecure.value, databaseRetry, database == null) {
                if (unlocked.value && deviceSecure.value) {
                    if (database == null) {
                        databaseLoadError = null
                        try {
                            database = withContext(Dispatchers.IO) {
                                ProductPhotoSharing.recoverInterruptedRestore(applicationContext)
                                GestionProDatabase.getInstance(applicationContext)
                            }
                        } catch (cancelled: kotlinx.coroutines.CancellationException) { throw cancelled }
catch (failure: Exception) {
                            database = null
                            databaseLoadError = failure.message ?: "No se pudo preparar el almacenamiento cifrado."
                        }
                    }
                } else {
                    database = null
                    databaseLoadError = null
                }
            }
            if (!deviceSecure.value) {
                DeviceSecuritySetupScreen {
                    startActivity(Intent(Settings.ACTION_SECURITY_SETTINGS))
                }
            } else if (!unlocked.value) {
                AppLockedScreen(onUnlock = {
                    if (!authenticationInProgress) {
                        authenticationInProgress = true
                        deviceAuthLauncher.launch(Intent(this@MainActivity, DeviceAuthenticationActivity::class.java))
                    }
                })
            } else if (database != null) {
                GestionProApp(
                    database = database!!,
                    onExternalPickerStarted = { externalSystemPickerInProgress = true },
                    onExternalPickerFinished = { externalSystemPickerInProgress = false },
                    initialNotice = pendingRestoreNotice,
                    initialNoticeIsError = pendingRestoreNoticeIsError,
                    onInitialNoticeConsumed = { pendingRestoreNotice = null; pendingRestoreNoticeIsError = false },
                    onRestoreReloadRequired = { notice, isError, requireReauthentication ->
                        pendingRestoreNotice = notice
                        pendingRestoreNoticeIsError = isError
                        database = null
                        if (requireReauthentication) unlocked.value = false else databaseRetry++
                    }
                )
            } else {
                Column(
                    modifier = Modifier.fillMaxSize().background(Navy).padding(24.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.Center
                ) {
                    Text("Protegiendo y preparando tus datos", color = Color.White, fontWeight = FontWeight.Bold)
                    Spacer(Modifier.height(12.dp))
                    if (databaseLoadError == null) {
                        CircularProgressIndicator(color = Blue)
                        Text("La primera protección puede tardar unos minutos. No cierres la aplicación.", color = Muted)
                    } else {
                        Text(databaseLoadError!!, color = Red)
                        Spacer(Modifier.height(12.dp))
                        Button(
                            onClick = { databaseRetry++ },
                            modifier = Modifier.fillMaxWidth(),
                            shape = RoundedCornerShape(15.dp),
                            colors = ButtonDefaults.buttonColors(
                                containerColor = Color(0xFF08DFFF),
                                contentColor = Navy
                            ),
                            contentPadding = PaddingValues(horizontal = 18.dp, vertical = 14.dp)
                        ) {
                            Text(
                                "Reintentar sin borrar mis datos",
                                fontWeight = FontWeight.Bold,
                                maxLines = 2,
                                softWrap = true,
                                textAlign = androidx.compose.ui.text.style.TextAlign.Center
                            )
                        }
                    }
                }
            }
        }
    }

    override fun onRetainCustomNonConfigurationInstance(): Any = MainActivityRetainedState(
        unlocked = unlockedState?.value ?: false,
        authenticationInProgress = authenticationInProgress,
        database = databaseState?.value
    )

    override fun onResume() {
        super.onResume()
        val keyguard = getSystemService(KEYGUARD_SERVICE) as KeyguardManager
        deviceSecureState?.value = keyguard.isDeviceSecure
    }

    override fun onStop() {
        super.onStop()
        // Moving the app to the background must not discard the authenticated Compose tree.
        // A real process/activity recreation starts locked because the initial state is false.
        // This preserves the current screen and form state during ordinary app switching.
    }

}

private data class DashboardLoad(
    val summary: DashboardSummary,
    val receivablesAging: List<com.gestiopro.app.data.local.ReceivableAgingRow>,
    val payablesAging: List<com.gestiopro.app.data.local.PayableAgingRow>,
    val customers: List<CustomerEntity>,
    val products: List<ProductEntity>,
    val suppliers: List<SupplierEntity>,
    val sales: List<SaleEntity>,
    val purchases: List<PurchaseEntity>,
    val expenses: List<ExpenseEntity>,
    val receivables: List<SaleEntity>,
    val payables: List<PurchaseEntity>,
    val productDemand: List<ProductDemand>,
    val report: PeriodReport,
    val profit: PeriodProfit,
    val currencyMetadata: List<TransactionCurrencyEntity>,
    val previousClosing: PeriodClosingEntity?,
    val previousClosingCurrencyBreakdown: List<PeriodClosingCurrencyBreakdownEntity>,
    val closingHistory: List<PeriodClosingEntity>,
    val forecast: SalesForecast?,
    val recentActivities: List<ReportTransactionRow>,
)

@Composable
private fun GestionProApp(
    database: GestionProDatabase,
    onExternalPickerStarted: () -> Unit,
    onExternalPickerFinished: () -> Unit,
    initialNotice: String?,
    initialNoticeIsError: Boolean,
    onInitialNoticeConsumed: () -> Unit,
    onRestoreReloadRequired: (String, Boolean, Boolean) -> Unit
) {
    var section by rememberSaveable { mutableStateOf(Section.HOME) }
    var previousFeedbackSection by remember { mutableStateOf(section) }
    val wideLayout = LocalConfiguration.current.screenWidthDp >= 840
    var showMoreMenu by remember { mutableStateOf(false) }
    var refresh by remember { mutableIntStateOf(0) }
    var summary by remember { mutableStateOf<DashboardSummary?>(null) }
    var report by remember { mutableStateOf<PeriodReport?>(null) }
    var profit by remember { mutableStateOf<PeriodProfit?>(null) }
    var reportCurrencyMetadata by remember { mutableStateOf(emptyList<TransactionCurrencyEntity>()) }
    var reportStartDate by rememberSaveable { mutableStateOf(LocalDate.now().withDayOfMonth(1).toString()) }
    var reportEndDate by rememberSaveable { mutableStateOf(LocalDate.now().toString()) }
    var previousClosing by remember { mutableStateOf<PeriodClosingEntity?>(null) }
    var previousClosingCurrencyBreakdown by remember { mutableStateOf(emptyList<PeriodClosingCurrencyBreakdownEntity>()) }
    var closingHistory by remember { mutableStateOf(emptyList<PeriodClosingEntity>()) }
    var cashOpeningHistory by remember { mutableStateOf(emptyList<CashOpeningBalanceEntity>()) }
    var bankOpeningHistory by remember { mutableStateOf(emptyList<BankOpeningBalanceEntity>()) }
    var bankAccounts by remember { mutableStateOf(emptyList<BankAccountEntity>()) }
    var bankAccountBalances by remember { mutableStateOf(emptyList<BankAccountBalanceRow>()) }
    var bankBalanceSnapshot by remember { mutableStateOf<BankBalanceSnapshot?>(null) }
    var cashTransactions by remember { mutableStateOf(emptyList<ReportTransactionRow>()) }
    var bankTransactions by remember { mutableStateOf(emptyList<BankMovementRow>()) }
    var inventoryReportRows by remember { mutableStateOf(emptyList<InventoryMovementReportRow>()) }
    var receivablesAgingRows by remember { mutableStateOf(emptyList<ReceivableAgingRow>()) }
    var payablesAgingRows by remember { mutableStateOf(emptyList<PayableAgingRow>()) }
    var reportAuxiliariesLoading by remember { mutableStateOf(false) }
    var editingCustomerId by rememberSaveable { mutableStateOf<String?>(null) }
    var editingSupplierId by rememberSaveable { mutableStateOf<String?>(null) }
    var editingProductId by rememberSaveable { mutableStateOf<String?>(null) }
    var productFilter by rememberSaveable { mutableStateOf("") }
    var productStatusFilter by rememberSaveable { mutableStateOf("ACTIVE") }
    var customerFilter by rememberSaveable { mutableStateOf("") }
    var supplierFilter by rememberSaveable { mutableStateOf("") }
    var customerEditorExpanded by rememberSaveable { mutableStateOf(false) }
    var supplierEditorExpanded by rememberSaveable { mutableStateOf(false) }
    var customerStatusFilter by rememberSaveable { mutableStateOf("ACTIVE") }
    var supplierStatusFilter by rememberSaveable { mutableStateOf("ACTIVE") }
    var expandedCustomerStatementId by rememberSaveable { mutableStateOf<String?>(null) }
    var expandedSupplierStatementId by rememberSaveable { mutableStateOf<String?>(null) }
    var saleCancelTarget by remember { mutableStateOf<SaleEntity?>(null) }
    var purchaseCancelTarget by remember { mutableStateOf<PurchaseEntity?>(null) }
    var customers by remember { mutableStateOf(emptyList<CustomerEntity>()) }
    var products by remember { mutableStateOf(emptyList<ProductEntity>()) }
    var suppliers by remember { mutableStateOf(emptyList<SupplierEntity>()) }
    var sales by remember { mutableStateOf(emptyList<SaleEntity>()) }
    var purchases by remember { mutableStateOf(emptyList<PurchaseEntity>()) }
    var salesPageIndex by remember { mutableIntStateOf(0) }
    var purchasesPageIndex by remember { mutableIntStateOf(0) }
    var salesHistoryExpanded by rememberSaveable { mutableStateOf(false) }
    var purchasesHistoryExpanded by rememberSaveable { mutableStateOf(false) }
    var inventoryHistoryExpanded by rememberSaveable { mutableStateOf(false) }
    var inventoryReportPage by rememberSaveable { mutableIntStateOf(0) }
    var inventoryReportTotal by remember { mutableIntStateOf(0) }
    var productionHistoryExpanded by rememberSaveable { mutableStateOf(false) }
    var bankHistoryExpanded by rememberSaveable { mutableStateOf(false) }
    var cashHistoryExpanded by rememberSaveable { mutableStateOf(false) }
    var bankMovementPageIndex by rememberSaveable { mutableIntStateOf(0) }
    var cashMovementPageIndex by rememberSaveable { mutableIntStateOf(0) }
    var closingHistoryExpanded by rememberSaveable { mutableStateOf(false) }
    var reportBreakdownsExpanded by rememberSaveable { mutableStateOf(false) }
    var reportAuxiliariesExpanded by rememberSaveable { mutableStateOf(false) }
    var expenseHistoryExpanded by rememberSaveable { mutableStateOf(false) }
    var voidedExpenseHistoryExpanded by rememberSaveable { mutableStateOf(false) }
    var salesTotal by remember { mutableIntStateOf(0) }
    var purchasesTotal by remember { mutableIntStateOf(0) }
    var expenses by remember { mutableStateOf(emptyList<ExpenseEntity>()) }
    var voidedExpenses by remember { mutableStateOf(emptyList<ExpenseEntity>()) }
    var expenseCurrencyMetadata by remember { mutableStateOf(emptyMap<String, TransactionCurrencyEntity>()) }
    var expenseExchangeRates by remember { mutableStateOf(emptyMap<String, ExchangeRateEntity>()) }
    var expenseToVoid by remember { mutableStateOf<ExpenseEntity?>(null) }
    var expenseVoidReason by remember { mutableStateOf("") }
    var receivables by remember { mutableStateOf(emptyList<SaleEntity>()) }
    var payables by remember { mutableStateOf(emptyList<PurchaseEntity>()) }
    var dashboardReceivablesAging by remember { mutableStateOf(emptyList<com.gestiopro.app.data.local.ReceivableAgingRow>()) }
    var dashboardPayablesAging by remember { mutableStateOf(emptyList<com.gestiopro.app.data.local.PayableAgingRow>()) }
    var stockMovementHistory by remember { mutableStateOf(emptyList<StockMovementEntity>()) }
    var productionBatches by remember { mutableStateOf(emptyList<ProductionBatchEntity>()) }
    var productionPageIndex by rememberSaveable { mutableIntStateOf(0) }
    var productionTotal by remember { mutableIntStateOf(0) }
    var expandedProductionBatchId by remember { mutableStateOf<String?>(null) }
    var productionConsumptionDetails by remember { mutableStateOf<Map<String, List<ProductionConsumptionEntity>>>(emptyMap()) }
    var stockMovementTotal by remember { mutableIntStateOf(0) }
    var stockMovementPage by remember { mutableIntStateOf(0) }
    var productDemand by remember { mutableStateOf(emptyList<ProductDemand>()) }
    var forecast by remember { mutableStateOf<SalesForecast?>(null) }
    var monthlySalesHistory by remember { mutableStateOf(emptyList<MonthlyAmount>()) }
    var monthlyPurchaseHistory by remember { mutableStateOf(emptyList<MonthlyAmount>()) }
    var recentActivities by remember { mutableStateOf(emptyList<ReportTransactionRow>()) }
    var message by remember { mutableStateOf(if (initialNoticeIsError) null else initialNotice) }
    var failure by remember { mutableStateOf(if (initialNoticeIsError) initialNotice else null) }
    LaunchedEffect(initialNotice) {
        if (initialNotice != null) onInitialNoticeConsumed()
    }
    LaunchedEffect(message) {
        if (message != null) {
            delay(4_000)
            message = null
        }
    }
    LaunchedEffect(failure) {
        if (failure != null) {
            delay(5_000)
            failure = null
        }
    }
    LaunchedEffect(section) {
        if (previousFeedbackSection != section) {
            message = null
            failure = null
            previousFeedbackSection = section
        }
    }
    val context = LocalContext.current
    var businessProfile by remember { mutableStateOf(BusinessProfile.load(context)) }
    var moduleFeatureSettings by remember { mutableStateOf<ModuleFeatureSettingsEntity?>(null) }
    LaunchedEffect(database, refresh) {
        try {
            val loaded = withContext(Dispatchers.IO) { database.gestionProDao().moduleFeatureSettings() }
            val normalized = when {
                loaded == null -> ModuleFeatureSettingsEntity(
                    servicesEnabled = true,
                    agendaEnabled = true,
                    agendaMode = "BOTH",
                    updatedAt = LocalDateTime.now().toString()
                )
                loaded.updatedAt.isBlank() -> loaded.copy(
                    servicesEnabled = true,
                    agendaEnabled = true,
                    agendaMode = "BOTH",
                    updatedAt = LocalDateTime.now().toString()
                )
                loaded.agendaMode !in setOf("GENERAL", "SERVICES", "BOTH") ->
                    loaded.copy(agendaMode = "BOTH", updatedAt = LocalDateTime.now().toString())
                !loaded.servicesEnabled && loaded.agendaMode != "GENERAL" ->
                    loaded.copy(agendaMode = "GENERAL", updatedAt = LocalDateTime.now().toString())
                else -> loaded
            }
            if (loaded == null || normalized != loaded) {
                withContext(Dispatchers.IO) { database.gestionProDao().saveModuleFeatureSettings(normalized) }
            }
            moduleFeatureSettings = normalized
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (error: Exception) {
            failure = error.message ?: "No se pudieron cargar las preferencias de módulos."
        }
    }
    LaunchedEffect(section, moduleFeatureSettings) {
        val settings = moduleFeatureSettings ?: return@LaunchedEffect
        if ((section == Section.SERVICES && !settings.servicesEnabled) ||
            (section == Section.AGENDA && !settings.agendaEnabled)
        ) {
            section = Section.HOME
            message = "Ese módulo está desactivado. Puedes volver a activarlo desde el Centro de Control."
        }
    }
    var currencyChangeAllowed by remember { mutableStateOf(false) }
    LaunchedEffect(businessProfile.productionModuleEnabled, section) {
        if (!businessProfile.productionModuleEnabled && section == Section.PRODUCTION) {
            section = Section.HOME
        }
    }
    LaunchedEffect(businessProfile.currencyCode) { BusinessCurrency.code = businessProfile.currencyCode }
    LaunchedEffect(refresh) {
        currencyChangeAllowed = withContext(Dispatchers.IO) { database.gestionProDao().financialOperationCount() == 0 }
    }
    LaunchedEffect(refresh, section, productionPageIndex, businessProfile.productionModuleEnabled) {
        if (section == Section.PRODUCTION && businessProfile.productionModuleEnabled) {
            try {
                val page = withContext(Dispatchers.IO) {
                    val dao = database.gestionProDao()
                    dao.productionBatchesPage(HISTORY_PAGE_SIZE, productionPageIndex * HISTORY_PAGE_SIZE) to dao.productionBatchCount()
                }
                productionBatches = page.first
                productionTotal = page.second
            } catch (cancelled: kotlinx.coroutines.CancellationException) { throw cancelled }
            catch (error: Exception) {
                failure = error.message ?: "No se pudo cargar el historial de producción."
            }
        }
    }
    val welcomePreferences = remember(context) {
        context.getSharedPreferences("primordiasyn_ui", android.content.Context.MODE_PRIVATE)
    }
    var showWelcomeIntro by rememberSaveable {
        mutableStateOf(
            shouldShowWelcomeIntro(
                welcomeAlreadySeen = welcomePreferences.getBoolean(
                    "welcome_intro_seen",
                    businessProfile.businessName.isNotBlank()
                ),
                businessName = businessProfile.businessName
            )
        )
    }
    var pendingProductPhotoId by rememberSaveable { mutableStateOf<String?>(null) }
    var productPhotoRevision by remember { mutableIntStateOf(0) }
    val productPhotoPicker = rememberLauncherForActivityResult(ActivityResultContracts.GetContent()) { uri ->
        onExternalPickerFinished()
        val productId = pendingProductPhotoId
        pendingProductPhotoId = null
        if (uri != null && productId != null) {
            try {
                ProductPhotoSharing.saveProductPhoto(context, productId, uri)
                productPhotoRevision++
                message = "Fotografía del producto guardada."
                failure = null
            } catch (cancelled: kotlinx.coroutines.CancellationException) { throw cancelled }
catch (error: Exception) {
                failure = error.message ?: "No se pudo guardar la fotografía."
            }
        }
    }
    val previousMonth = LocalDate.now().minusMonths(1).format(java.time.format.DateTimeFormatter.ofPattern("yyyy-MM"))
    var closingMonth by rememberSaveable { mutableStateOf(previousMonth) }
    val transferScope = rememberCoroutineScope()
    var transferBusy by remember { mutableStateOf(false) }
    var showBackupPasswordDialog by remember { mutableStateOf(false) }
    var showRestorePasswordDialog by remember { mutableStateOf(false) }
    var backupPassword by remember { mutableStateOf("") }
    var backupPasswordConfirm by remember { mutableStateOf("") }
    var restorePassword by remember { mutableStateOf("") }
    var pendingTransferPassword by remember { mutableStateOf("") }
    val backupLauncher = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/octet-stream")) { uri ->
        onExternalPickerFinished()
        if (uri != null) transferScope.launch {
            val secret = pendingTransferPassword.toCharArray()
            pendingTransferPassword = ""
            transferBusy = true
            var backupReloadNotice: String? = null
            var backupReloadIsError = false
            try {
                withContext(Dispatchers.IO) {
                    val verificationSecret = secret.copyOf()
                    try {
                        val destination = context.contentResolver.openOutputStream(uri, "wt")
                            ?: throw IllegalStateException("No se pudo abrir el archivo de destino para escribir el respaldo.")
                        destination.use { output ->
                            DatabaseTransfer.export(context, output, secret)
                            output.flush()
                        }
                        val savedBackup = context.contentResolver.openInputStream(uri)
                            ?: throw IllegalStateException("El archivo se creó, pero no se pudo volver a leer para verificarlo.")
                        savedBackup.use { input ->
                            DatabaseTransfer.verifyBackup(context, input, verificationSecret)
                        }
                    } finally {
                        verificationSecret.fill(0.toChar())
                    }
                }
                backupReloadNotice = "Respaldo cifrado guardado y verificado correctamente. Se comprobó que contiene una base de datos íntegra. Conserva el PIN: no se puede recuperar si lo pierdes."
                failure = null
            } catch (cancelled: kotlinx.coroutines.CancellationException) { throw cancelled }
catch (error: Exception) {
                backupReloadNotice = "No se pudo crear la copia: " + (error.message ?: "error de almacenamiento")
                backupReloadIsError = true
            } finally {
                secret.fill(0.toChar())
                pendingTransferPassword = ""
                transferBusy = false
            }
            // DatabaseTransfer.export closes Room while SQLCipher builds the
            // portable snapshot. Replace the Activity's cached Room reference
            // after every attempt so the UI never keeps using that closed instance.
            backupReloadNotice?.let { onRestoreReloadRequired(it, backupReloadIsError, false) }
        } else {
            pendingTransferPassword = ""
        }
    }
    val restoreLauncher = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        onExternalPickerFinished()
        if (uri != null) transferScope.launch {
            val secret = pendingTransferPassword.toCharArray()
            pendingTransferPassword = ""
            transferBusy = true
            try {
                withContext(Dispatchers.IO) {
                    context.contentResolver.openInputStream(uri)?.use { DatabaseTransfer.restore(context, it, secret) }
                        ?: throw IllegalStateException("No se pudo leer el archivo seleccionado.")
                }
                onRestoreReloadRequired(
                    "Respaldo restaurado correctamente. Confirma tu huella para volver a entrar.",
                    false,
                    true
                )
            } catch (cancelled: kotlinx.coroutines.CancellationException) { throw cancelled }
catch (error: Exception) {
                val details = buildString {
                    append(error.message ?: "contraseña incorrecta o archivo inválido")
                    error.suppressed.forEach { suppressed ->
                        append(" · ")
                        append(suppressed.message ?: "falló una operación de recuperación")
                    }
                }
                onRestoreReloadRequired(
                    "No se pudo restaurar el respaldo. Se intentará recuperar la base anterior. Detalle: $details",
                    true,
                    false
                )
            } finally {
                secret.fill(0.toChar())
                pendingTransferPassword = ""
                transferBusy = false
            }
        } else {
            pendingTransferPassword = ""
        }
    }
    val reportPdfLauncher = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/pdf")) { uri ->
        onExternalPickerFinished()
        if (uri != null) {
            val snapshot = report
            val profitSnapshot = profit
            if (snapshot == null || profitSnapshot == null) {
                failure = "No hay datos completos del reporte para exportar."
            } else {
                val selectedStartDate = reportStartDate
                val selectedEndDate = reportEndDate
                transferScope.launch {
                    transferBusy = true
                    try {
                        withContext(Dispatchers.IO) {
                            val (startDate, endDate) = exclusiveReportDateRange(selectedStartDate, selectedEndDate)
                            database.withTransaction {
                                val dao = database.gestionProDao()
                                // Summary, profit and every detail page share one SQLite read snapshot.
                                val freshReport = dao.periodReport(startDate, endDate)
                                val freshProfit = dao.periodProfit(startDate, endDate)
                                val currencyMetadata = dao.transactionCurrencyMetadataBetween(
                                    startDate + "T00:00:00", endDate + "T00:00:00"
                                )
                                val closingMonth = closedMonthForReportRange(selectedStartDate, selectedEndDate)
                                val closingCurrencySnapshot = closingMonth?.let { month ->
                                    dao.periodClosingForMonth(month)?.let { closing ->
                                        dao.periodClosingCurrencyBreakdown(closing.id)
                                    }
                                }
                                context.contentResolver.openOutputStream(uri)?.use { output ->
                                    writePeriodReportPdf(
                                        outputStream = output,
                                        selectedStartDate = selectedStartDate,
                                        selectedEndDate = selectedEndDate,
                                        report = freshReport,
                                        profit = freshProfit,
                                        currencyCode = BusinessCurrency.code,
                                        money = { cents -> money(cents) },
                                        currencyMetadata = currencyMetadata,
                                        closingCurrencySnapshot = closingCurrencySnapshot,
                                        transactionPage = { pageSize, offset ->
                                            dao.periodTransactionsPage(startDate, endDate, pageSize, offset)
                                        }
                                    )
                                } ?: throw IllegalStateException("No se pudo abrir el archivo seleccionado.")
                            }
                        }
                        message = "Reporte PDF con resumen y detalle completo exportado correctamente."
                        failure = null
                    } catch (cancelled: kotlinx.coroutines.CancellationException) { throw cancelled }
catch (error: Exception) {
                        failure = "No se pudo exportar el PDF: " + (error.message ?: "error de escritura")
                    } finally {
                        transferBusy = false
                    }
                }
            }
        }
    }
    val reportExportLauncher = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("text/csv")) { uri ->
        onExternalPickerFinished()
        if (uri != null) {
            val snapshot = report
            val profitSnapshot = profit
            if (snapshot == null || profitSnapshot == null) {
                failure = "No hay datos completos del reporte para exportar."
            } else {
                val selectedStartDate = reportStartDate
                val selectedEndDate = reportEndDate
                transferScope.launch {
                    transferBusy = true
                    try {
                        withContext(Dispatchers.IO) {
                            val (start, end) = exclusiveReportDateRange(selectedStartDate, selectedEndDate)
                            database.withTransaction {
                                val dao = database.gestionProDao()
                                // Summary, profit and every detail page share one SQLite read snapshot.
                                val freshReport = dao.periodReport(start, end)
                                val freshProfit = dao.periodProfit(start, end)
                                val currencyMetadata = dao.transactionCurrencyMetadataBetween(
                                    start + "T00:00:00", end + "T00:00:00"
                                )
                                val closingMonth = closedMonthForReportRange(selectedStartDate, selectedEndDate)
                                val closingCurrencySnapshot = closingMonth?.let { month ->
                                    dao.periodClosingForMonth(month)?.let { closing ->
                                        dao.periodClosingCurrencyBreakdown(closing.id)
                                    }
                                }
                                context.contentResolver.openOutputStream(uri)?.bufferedWriter(Charsets.UTF_8)?.use { writer ->
                                    writer.write(monthlyReportCsv("$selectedStartDate al $selectedEndDate", freshReport, freshProfit, BusinessCurrency.code, currencyMetadata, closingCurrencySnapshot))
                                    var offset = 0
                                    var headerWritten = false
                                    while (true) {
                                        val page = dao.periodTransactionsPage(start, end, 500, offset)
                                        if (page.isEmpty()) {
                                            if (!headerWritten) writer.write(reportTransactionsCsv(emptyList(), currencyCode = BusinessCurrency.code))
                                            break
                                        }
                                        writer.write(reportTransactionsCsv(page, includeHeader = !headerWritten, currencyCode = BusinessCurrency.code))
                                        headerWritten = true
                                        offset = Math.addExact(offset, page.size)
                                        if (page.size < 500) break
                                    }
                                } ?: throw IllegalStateException("No se pudo abrir el archivo seleccionado.")
                            }
                        }
                        message = "Reporte CSV con resumen y detalle de operaciones exportado correctamente."
                        failure = null
                    } catch (cancelled: kotlinx.coroutines.CancellationException) { throw cancelled }
catch (error: Exception) {
                        failure = "No se pudo exportar el reporte: " + (error.message ?: "error de escritura")
                    } finally {
                        transferBusy = false
                    }
                }
            }
        }
    }

    val inventoryCsvLauncher = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("text/csv")) { uri ->
        onExternalPickerFinished()
        if (uri != null) {
            val start = reportStartDate
            val end = reportEndDate
            transferScope.launch {
                transferBusy = true
                try {
                    val movementCount = withContext(Dispatchers.IO) {
                        val startDate = LocalDate.parse(start)
                        val endDate = LocalDate.parse(end)
                        require(!endDate.isBefore(startDate) && !endDate.isAfter(LocalDate.now())) {
                            "El rango del auxiliar de inventario no es válido."
                        }
                        val startInclusive = startDate.toString() + "T00:00:00"
                        val endExclusive = endDate.plusDays(1).toString() + "T00:00:00"
                        database.withTransaction {
                            val dao = database.gestionProDao()
                            val count = dao.inventoryMovementsReportCount(startInclusive, endExclusive, null)
                            context.contentResolver.openOutputStream(uri)?.bufferedWriter(Charsets.UTF_8)?.use { writer ->
                                var offset = 0
                                var headerWritten = false
                                while (true) {
                                    val page = dao.inventoryMovementsReportPage(
                                        startInclusive, endExclusive, null, 500, offset
                                    )
                                    if (page.isEmpty()) {
                                        if (!headerWritten) writer.write(inventoryMovementsCsv(emptyList(), BusinessCurrency.code))
                                        break
                                    }
                                    writer.write(inventoryMovementsCsv(page, BusinessCurrency.code, includeHeader = !headerWritten))
                                    headerWritten = true
                                    offset = Math.addExact(offset, page.size)
                                    if (page.size < 500) break
                                }
                            } ?: throw IllegalStateException("No se pudo abrir el archivo de inventario.")
                            count
                        }
                    }
                    message = if (movementCount == 0) {
                        "El auxiliar de inventario se generó; no hay movimientos en el rango seleccionado."
                    } else {
                        "Auxiliar de inventario exportado correctamente (" + movementCount + " movimientos)."
                    }
                    failure = null
                } catch (cancelled: kotlinx.coroutines.CancellationException) { throw cancelled }
catch (error: Exception) {
                    failure = "No se pudo exportar inventario: " + (error.message ?: "error de escritura")
                } finally {
                    transferBusy = false
                }
            }
        }
    }
    val receivablesCsvLauncher = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("text/csv")) { uri ->
        onExternalPickerFinished()
        if (uri != null) {
            val calculatedAt = LocalDate.now().toString()
            transferScope.launch {
                transferBusy = true
                try {
                    val rows = withContext(Dispatchers.IO) {
                        val freshRows = database.gestionProDao().receivablesAging(calculatedAt)
                        context.contentResolver.openOutputStream(uri)?.bufferedWriter(Charsets.UTF_8)?.use {
                            it.write(receivablesAgingCsv(freshRows, calculatedAt, BusinessCurrency.code))
                        } ?: throw IllegalStateException("No se pudo abrir el archivo de cuentas por cobrar.")
                        freshRows
                    }
                    receivablesAgingRows = rows
                    message = if (rows.isEmpty()) {
                        "El auxiliar de CxC se generó; no hay registros pendientes de cobro."
                    } else {
                        "Auxiliar de cuentas por cobrar exportado correctamente (" + rows.size + " registros)."
                    }
                    failure = null
                } catch (cancelled: kotlinx.coroutines.CancellationException) { throw cancelled }
catch (error: Exception) {
                    failure = "No se pudo exportar CxC: " + (error.message ?: "error de escritura")
                } finally {
                    transferBusy = false
                }
            }
        }
    }

    val payablesCsvLauncher = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("text/csv")) { uri ->
        onExternalPickerFinished()
        if (uri != null) {
            val calculatedAt = LocalDate.now().toString()
            transferScope.launch {
                transferBusy = true
                try {
                    val rows = withContext(Dispatchers.IO) {
                        val freshRows = database.gestionProDao().payablesAging(calculatedAt)
                        context.contentResolver.openOutputStream(uri)?.bufferedWriter(Charsets.UTF_8)?.use {
                            it.write(payablesAgingCsv(freshRows, calculatedAt, BusinessCurrency.code))
                        } ?: throw IllegalStateException("No se pudo abrir el archivo de cuentas por pagar.")
                        freshRows
                    }
                    payablesAgingRows = rows
                    message = if (rows.isEmpty()) {
                        "El auxiliar de CxP se generó; no hay registros pendientes de pago."
                    } else {
                        "Auxiliar de cuentas por pagar exportado correctamente (" + rows.size + " registros)."
                    }
                    failure = null
                } catch (cancelled: kotlinx.coroutines.CancellationException) { throw cancelled }
catch (error: Exception) {
                    failure = "No se pudo exportar CxP: " + (error.message ?: "error de escritura")
                } finally {
                    transferBusy = false
                }
            }
        }
    }

    LaunchedEffect(refresh, stockMovementPage) {
        try {
            val pageResult = withContext(Dispatchers.IO) {
                val dao = database.gestionProDao()
                dao.stockMovementsPage(30, stockMovementPage * 30) to dao.stockMovementCount()
            }
            stockMovementHistory = pageResult.first
            stockMovementTotal = pageResult.second
        } catch (cancelled: kotlinx.coroutines.CancellationException) { throw cancelled }
catch (error: Exception) {
            failure = error.message ?: "No se pudo cargar el historial de movimientos."
        }
    }

    LaunchedEffect(refresh, reportStartDate, reportEndDate) {
        // Never leave figures from the previous period visible while the new range loads.
        report = null
        profit = null
        reportCurrencyMetadata = emptyList()
        cashTransactions = emptyList()
        bankTransactions = emptyList()
        inventoryReportRows = emptyList()
        receivablesAgingRows = emptyList()
        payablesAgingRows = emptyList()
        try {
            val selectedReportStart = runCatching { LocalDate.parse(reportStartDate) }.getOrNull()
            val selectedReportEnd = runCatching { LocalDate.parse(reportEndDate) }.getOrNull()
            if (selectedReportStart == null || selectedReportEnd == null ||
                selectedReportEnd.isBefore(selectedReportStart) || selectedReportEnd.isAfter(LocalDate.now())) {
                failure = "Selecciona un rango válido en formato AAAA-MM-DD; la fecha final no puede ser futura."
                return@LaunchedEffect
            }
            val reportStart = selectedReportStart.toString()
            val reportEnd = selectedReportEnd.plusDays(1).toString()
            val dao = database.gestionProDao()
            val today = LocalDate.now()
            val monthStart = today.withDayOfMonth(1).toString()
            val nextMonth = today.withDayOfMonth(1).plusMonths(1).toString()
            val demandStart = today.minusDays(90).toString()
            val loaded = withContext(Dispatchers.IO) {
                val salesHistory = dao.monthlySalesTotals()
                val purchaseHistory = dao.monthlyPurchaseTotals()
                val monthlySales = salesHistory.associate { YearMonth.parse(it.month) to it.totalCents }
                DashboardLoad(
                    summary = dao.dashboardSummary(today.toString()),
                    receivablesAging = dao.receivablesAging(today.toString()),
                    payablesAging = dao.payablesAging(today.toString()),
                    customers = dao.allCustomers(),
                    products = dao.allProducts(),
                    suppliers = dao.allSuppliers(),
                    sales = dao.salesPage(HISTORY_PAGE_SIZE, salesPageIndex * HISTORY_PAGE_SIZE),
                    purchases = dao.purchasesPage(HISTORY_PAGE_SIZE, purchasesPageIndex * HISTORY_PAGE_SIZE),
                    expenses = dao.expensesBetween(monthStart, nextMonth),
                    receivables = dao.openReceivables(),
                    payables = dao.openPayables(),
                    productDemand = dao.productDemandBetween(demandStart, today.plusDays(1).toString()),
                    report = dao.periodReport(reportStart, reportEnd),
                    profit = dao.periodProfit(reportStart, reportEnd),
                    currencyMetadata = dao.transactionCurrencyMetadataBetween(
                        reportStart + "T00:00:00", reportEnd + "T00:00:00"
                    ),
                    previousClosing = dao.periodClosingForMonth(previousMonth),
                    previousClosingCurrencyBreakdown = dao.periodClosingForMonth(previousMonth)?.let { dao.periodClosingCurrencyBreakdown(it.id) } ?: emptyList(),
                    closingHistory = dao.allPeriodClosings(),
                    forecast = forecastNextMonthFromHistory(monthlySales, YearMonth.from(today)),
                    recentActivities = dao.recentBusinessActivities(10),
                )
            }
            summary = loaded.summary
            dashboardReceivablesAging = loaded.receivablesAging
            dashboardPayablesAging = loaded.payablesAging
            customers = loaded.customers
            products = loaded.products
            suppliers = loaded.suppliers
            sales = loaded.sales
            purchases = loaded.purchases
            expenses = loaded.expenses
            voidedExpenses = withContext(Dispatchers.IO) { dao.voidedExpensesBetween(monthStart, nextMonth) }
            val expenseIds = (loaded.expenses + voidedExpenses).map { it.id }.distinct()
            val currencyHistory = if (expenseIds.isEmpty()) emptyList() else withContext(Dispatchers.IO) {
                dao.expenseCurrencyMetadata(expenseIds)
            }
            expenseCurrencyMetadata = currencyHistory.associateBy { it.referenceId }
            val rateIds = currencyHistory.mapNotNull { it.exchangeRateId }.distinct()
            expenseExchangeRates = if (rateIds.isEmpty()) emptyMap() else withContext(Dispatchers.IO) {
                dao.exchangeRatesByIds(rateIds).associateBy { it.id }
            }
            receivables = loaded.receivables
            payables = loaded.payables
            productDemand = loaded.productDemand
            report = loaded.report
            profit = loaded.profit
            reportCurrencyMetadata = loaded.currencyMetadata
            previousClosing = loaded.previousClosing
            previousClosingCurrencyBreakdown = loaded.previousClosingCurrencyBreakdown
            closingHistory = loaded.closingHistory
            forecast = loaded.forecast
            recentActivities = loaded.recentActivities
            monthlySalesHistory = withContext(Dispatchers.IO) { dao.monthlySalesTotals() }
            monthlyPurchaseHistory = withContext(Dispatchers.IO) { dao.monthlyPurchaseTotals() }
            failure = null
        } catch (cancelled: kotlinx.coroutines.CancellationException) { throw cancelled }
catch (e: Exception) {
            failure = e.message ?: "No se pudieron cargar los datos."
        }
    }

    LaunchedEffect(refresh, reportStartDate, reportEndDate) {
        // Do not display a bank balance calculated for the previous end date.
        bankBalanceSnapshot = null
        try {
            val dao = database.gestionProDao()
            val loadedOpeningHistory = withContext(Dispatchers.IO) {
                Triple(
                    dao.cashOpeningBalancesPage(10, 0),
                    dao.bankOpeningBalancesPage(10, 0),
                    dao.activeBankAccounts()
                )
            }
            cashOpeningHistory = loadedOpeningHistory.first
            bankOpeningHistory = loadedOpeningHistory.second
            bankAccounts = loadedOpeningHistory.third
            val end = runCatching { LocalDate.parse(reportEndDate).plusDays(1).toString() }.getOrNull()
            bankAccountBalances = if (end != null) withContext(Dispatchers.IO) { dao.bankAccountBalancesAt(end) } else emptyList()
            bankBalanceSnapshot = if (end != null) withContext(Dispatchers.IO) { dao.bankBalanceAt(end) } else null
        } catch (cancelled: kotlinx.coroutines.CancellationException) { throw cancelled }
catch (error: Exception) {
            failure = error.message ?: "No se pudo cargar el historial de aperturas de caja."
        }
    }

    LaunchedEffect(reportStartDate, reportEndDate) {
        inventoryReportPage = 0
    }

    LaunchedEffect(refresh, reportStartDate, reportEndDate, section, inventoryReportPage) {
        if (section == Section.REPORTS) {
            val start = runCatching { LocalDate.parse(reportStartDate) }.getOrNull()
            val end = runCatching { LocalDate.parse(reportEndDate) }.getOrNull()
            if (start == null || end == null || end.isBefore(start) || end.isAfter(LocalDate.now())) {
                inventoryReportRows = emptyList()
                receivablesAgingRows = emptyList()
                payablesAgingRows = emptyList()
                reportAuxiliariesLoading = false
            } else {
                reportAuxiliariesLoading = true
                try {
                    val dao = database.gestionProDao()
                    val loaded = withContext(Dispatchers.IO) {
                        val startInclusive = start.toString() + "T00:00:00"
                        val endExclusive = end.plusDays(1).toString() + "T00:00:00"
                        val inventoryPage = dao.inventoryMovementsReportPage(
                            startInclusive, endExclusive, null, 100, inventoryReportPage * 100
                        )
                        val inventoryCount = dao.inventoryMovementsReportCount(startInclusive, endExclusive, null)
                        Triple(
                            inventoryPage to inventoryCount,
                            dao.receivablesAging(LocalDate.now().toString()),
                            dao.payablesAging(LocalDate.now().toString())
                        )
                    }
                    inventoryReportRows = loaded.first.first
                    inventoryReportTotal = loaded.first.second
                    receivablesAgingRows = loaded.second
                    payablesAgingRows = loaded.third
                    failure = null
                } catch (cancelled: kotlinx.coroutines.CancellationException) { throw cancelled }
catch (error: Exception) {
                    failure = error.message ?: "No se pudieron cargar los auxiliares de inventario, CxC y CxP."
                } finally {
                    reportAuxiliariesLoading = false
                }
            }
        }
    }


    LaunchedEffect(refresh, reportStartDate, reportEndDate) {
        bankMovementPageIndex = 0
        cashMovementPageIndex = 0
        val startDate = runCatching { LocalDate.parse(reportStartDate) }.getOrNull()
        val endDate = runCatching { LocalDate.parse(reportEndDate) }.getOrNull()
        if (startDate == null || endDate == null || endDate.isBefore(startDate) || endDate.isAfter(LocalDate.now())) {
            cashTransactions = emptyList()
            bankTransactions = emptyList()
            return@LaunchedEffect
        }
        try {
            val loadedLedgers = withContext(Dispatchers.IO) {
                val dao = database.gestionProDao()
                val rows = mutableListOf<ReportTransactionRow>()
                val start = startDate.toString()
                val end = endDate.plusDays(1).toString()
                // Keep all cash events in the selected range, independently of opening-balance date.
                var offset = 0
                while (true) {
                    val page = dao.periodTransactionsPage(start, end, 500, offset)
                    rows.addAll(page.filter { it.cashImpactCents != 0L })
                    offset = Math.addExact(offset, page.size)
                    if (page.size < 500) break
                }
                val bankRows = mutableListOf<BankMovementRow>()
                var bankOffset = 0
                while (true) {
                    val page = dao.bankMovementsBetween(
                        start + "T00:00:00", end + "T00:00:00", 500, bankOffset
                    )
                    bankRows.addAll(page)
                    bankOffset = Math.addExact(bankOffset, page.size)
                    if (page.size < 500) break
                }
                rows to bankRows
            }
            cashTransactions = loadedLedgers.first
            bankTransactions = loadedLedgers.second
        } catch (cancelled: kotlinx.coroutines.CancellationException) { throw cancelled }
catch (error: Exception) {
            failure = error.message ?: "No se pudieron cargar los movimientos de efectivo y banco."
            cashTransactions = emptyList()
            bankTransactions = emptyList()
        }
    }

    LaunchedEffect(refresh, salesPageIndex, section) {
        try {
            val dao = database.gestionProDao()
            val result = withContext(Dispatchers.IO) {
                val rows = if (section == Section.RETURNS) {
                    dao.salesForReturnSelectionPage(HISTORY_PAGE_SIZE, salesPageIndex * HISTORY_PAGE_SIZE)
                } else {
                    dao.salesPage(HISTORY_PAGE_SIZE, salesPageIndex * HISTORY_PAGE_SIZE)
                }
                val count = if (section == Section.RETURNS) dao.salesForReturnSelectionCount() else dao.salesCount()
                rows to count
            }
            sales = result.first
            salesTotal = result.second
        } catch (cancelled: kotlinx.coroutines.CancellationException) { throw cancelled }
catch (error: Exception) {
            failure = error.message ?: "No se pudo cargar el historial de ventas."
        }
    }

    LaunchedEffect(refresh, purchasesPageIndex, section) {
        try {
            val dao = database.gestionProDao()
            val result = withContext(Dispatchers.IO) {
                val rows = if (section == Section.PURCHASE_RETURNS) {
                    dao.purchasesForReturnSelectionPage(HISTORY_PAGE_SIZE, purchasesPageIndex * HISTORY_PAGE_SIZE)
                } else {
                    dao.purchasesPage(HISTORY_PAGE_SIZE, purchasesPageIndex * HISTORY_PAGE_SIZE)
                }
                val count = if (section == Section.PURCHASE_RETURNS) dao.purchasesForReturnSelectionCount() else dao.purchasesCount()
                rows to count
            }
            purchases = result.first
            purchasesTotal = result.second
        } catch (cancelled: kotlinx.coroutines.CancellationException) { throw cancelled }
catch (error: Exception) {
            failure = error.message ?: "No se pudo cargar el historial de compras."
        }
    }

    if (showWelcomeIntro) {
        PrimordiaSynWelcomeIntro(
            ownerName = businessProfile.ownerName,
            businessName = businessProfile.businessName,
            onContinue = {
                welcomePreferences.edit().putBoolean("welcome_intro_seen", true).apply()
                showWelcomeIntro = false
            }
        )
        return
    }

    MaterialTheme(
        colorScheme = darkColorScheme(
            primary = Color(0xFF08DFFF),
            onPrimary = Navy,
            secondary = Color(0xFFB58AFF),
            onSecondary = Navy,
            tertiary = Color(0xFF24E6A0),
            onTertiary = Navy,
            background = Navy,
            onBackground = Color(0xFFEAF3FF),
            surface = Panel,
            onSurface = Color.White,
            surfaceVariant = Color(0xFF17294B),
            onSurfaceVariant = Muted,
            outline = Color(0xFF52749F),
            outlineVariant = Color(0xFF315078),
            error = Red,
            onError = Color.White
        ),
        shapes = androidx.compose.material3.Shapes(
            extraSmall = RoundedCornerShape(8.dp),
            small = RoundedCornerShape(12.dp),
            medium = RoundedCornerShape(16.dp),
            large = RoundedCornerShape(22.dp),
            extraLarge = RoundedCornerShape(28.dp)
        )
    ) {
        Scaffold(
            containerColor = Color.Transparent,
            bottomBar = {
                if (!wideLayout) {
                NavigationBar(containerColor = Color(0xFF0B1530), contentColor = Color.White) {
                    NavigationBarItem(
                        selected = section == Section.HOME,
                        onClick = { section = Section.HOME },
                        icon = { Icon(Icons.Filled.Home, contentDescription = null, tint = sectionAccentColor(Section.HOME)) }, 
                        label = { Text("Inicio") },
                        colors = NavigationBarItemDefaults.colors(
                            selectedIconColor = Color(0xFF08DFFF), selectedTextColor = Color(0xFF08DFFF),
                            indicatorColor = Color(0xFF08DFFF).copy(alpha = 0.16f),
                            unselectedIconColor = Muted, unselectedTextColor = Muted
                        )
                    )
                    NavigationBarItem(
                        selected = section == Section.SALES,
                        onClick = { section = Section.SALES },
                        icon = { Icon(Icons.Filled.ShoppingCart, contentDescription = null, tint = sectionAccentColor(Section.SALES)) }, 
                        label = { Text("Ventas") },
                        colors = NavigationBarItemDefaults.colors(
                            selectedIconColor = Color(0xFF08DFFF), selectedTextColor = Color(0xFF08DFFF),
                            indicatorColor = Color(0xFF08DFFF).copy(alpha = 0.16f),
                            unselectedIconColor = Muted, unselectedTextColor = Muted
                        )
                    )
                    NavigationBarItem(
                        selected = section == Section.PRODUCTS,
                        onClick = { section = Section.PRODUCTS },
                        icon = { Icon(Icons.Filled.Inventory, contentDescription = null, tint = sectionAccentColor(Section.PRODUCTS)) }, 
                        label = { Text("Inventario") },
                        colors = NavigationBarItemDefaults.colors(
                            selectedIconColor = Color(0xFF08DFFF), selectedTextColor = Color(0xFF08DFFF),
                            indicatorColor = Color(0xFF08DFFF).copy(alpha = 0.16f),
                            unselectedIconColor = Muted, unselectedTextColor = Muted
                        )
                    )
                    NavigationBarItem(
                        selected = section !in setOf(Section.HOME, Section.SALES, Section.PRODUCTS),
                            onClick = { showMoreMenu = true },
                            icon = { Icon(Icons.Filled.MoreHoriz, contentDescription = null, tint = Color(0xFFB8C7DA)) }, 
                            label = { Text("Más") },
                            colors = NavigationBarItemDefaults.colors(
                                selectedIconColor = Color(0xFF08DFFF), selectedTextColor = Color(0xFF08DFFF),
                                indicatorColor = Color(0xFF08DFFF).copy(alpha = 0.16f),
                                unselectedIconColor = Muted, unselectedTextColor = Muted
                            )
                        )
                        DropdownMenu(expanded = showMoreMenu, onDismissRequest = { showMoreMenu = false }) {
                            val moreEntries = listOf(
                                "Clientes" to Section.CUSTOMERS,
                                "Proveedores" to Section.SUPPLIERS,
                                "Compras" to Section.PURCHASES,
                                "Devoluciones de ventas" to Section.RETURNS,
                                "Devoluciones a proveedores" to Section.PURCHASE_RETURNS,
                                "Por cobrar" to Section.RECEIVABLES,
                                "Por pagar" to Section.PAYABLES,
                                "Gastos" to Section.EXPENSES,
                                "Flujo de efectivo" to Section.CASH_FLOW,
                                "Reportes" to Section.REPORTS,
                                "Centro de Control" to Section.BUSINESS_PROFILE
                            ) + (if (moduleFeatureSettings?.servicesEnabled == true) listOf("Servicios" to Section.SERVICES) else emptyList()) + (if (moduleFeatureSettings?.agendaEnabled == true) listOf("Agenda" to Section.AGENDA) else emptyList()) + (if (businessProfile.productionModuleEnabled) listOf("Producción propia" to Section.PRODUCTION) else emptyList()) + listOf("Ayuda y soporte" to Section.HELP)
                            moreEntries.forEach { (label, destination) ->
                                val menuIcon = when (destination) {
                                    Section.CUSTOMERS -> Icons.Filled.People
                                    Section.SERVICES -> Icons.Filled.Build
                                    Section.AGENDA -> Icons.Filled.Event
                                    Section.SUPPLIERS -> Icons.Filled.Store
                                    Section.PURCHASES -> Icons.Filled.ShoppingBag
                                    Section.RETURNS -> Icons.Filled.Undo
                                    Section.PURCHASE_RETURNS -> Icons.Filled.AssignmentReturn
                                    Section.RECEIVABLES -> Icons.Filled.AttachMoney
                                    Section.PAYABLES -> Icons.Filled.Payment
                                    Section.EXPENSES -> Icons.Filled.ReceiptLong
                                    Section.CASH_FLOW -> Icons.Filled.AccountBalanceWallet
                                    Section.REPORTS -> Icons.Filled.Assessment
                                    Section.BUSINESS_PROFILE -> Icons.Filled.Settings
                                    Section.PRODUCTION -> Icons.Filled.Build
                                    else -> Icons.Filled.HelpOutline
                                }
                                val selected = section == destination
                                val menuAccent = sectionAccentColor(destination)
                                Surface(
                                    onClick = { section = destination; showMoreMenu = false },
                                    modifier = Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 3.dp),
                                    shape = RoundedCornerShape(14.dp),
                                    color = if (selected) Color(0xFF123B58) else Color(0xFF101B35),
                                    border = androidx.compose.foundation.BorderStroke(
                                        1.dp,
                                        if (selected) Color(0xFF08DFFF).copy(alpha = 0.85f) else Color(0xFF4774A8).copy(alpha = 0.42f)
                                    ),
                                    shadowElevation = if (selected) 5.dp else 1.dp
                                ) {
                                    Row(
                                        modifier = Modifier.fillMaxWidth().background(
                                            androidx.compose.ui.graphics.Brush.horizontalGradient(
                                                listOf(
                                                    if (selected) Color(0xFF123E59) else Color(0xFF101B35),
                                                    Color(0xFF171936)
                                                )
                                            )
                                        ).padding(horizontal = 13.dp, vertical = 12.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(13.dp)
                                    ) {
                                        Surface(
                                            shape = RoundedCornerShape(10.dp),
                                            color = menuAccent.copy(alpha = if (selected) 0.24f else 0.14f)
                                        ) {
                                            Icon(
                                                imageVector = menuIcon,
                                                contentDescription = null,
                                                tint = menuAccent,
                                                modifier = Modifier.padding(8.dp).size(21.dp)
                                            )
                                        }
                                        Text(
                                            text = label,
                                            color = Color.White,
                                            fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                                            fontSize = 14.sp,
                                            maxLines = 2,
                                            softWrap = true,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                        if (selected) {
                                            Spacer(Modifier.weight(1f))
                                            Box(Modifier.size(6.dp).background(Color(0xFF39E7FF), androidx.compose.foundation.shape.CircleShape))
                                        }
                                    }
                                }
                            }
                        }
                }
                }
            }
        ) { innerPadding ->
            Surface(
                Modifier.fillMaxSize().padding(innerPadding).background(
                    androidx.compose.ui.graphics.Brush.linearGradient(
                        listOf(Color(0xFF030817), Color(0xFF071A35), Color(0xFF100D2B), Color(0xFF06152D))
                    )
                ),
                color = Color.Transparent
            ) {
                Row(Modifier.fillMaxSize()) {
                    if (wideLayout) PrimordiaSynSidebar(section, businessProfile.productionModuleEnabled, moduleFeatureSettings?.servicesEnabled == true, moduleFeatureSettings?.agendaEnabled == true, onSelect = { section = it })
                    LazyColumn(
                    Modifier.weight(1f).fillMaxHeight().padding(horizontal = 16.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                item { Header(businessProfile.ownerName, businessProfile.businessName) }
                if (message != null) item { Text(message!!, color = Green, modifier = Modifier.fillMaxWidth().background(Panel, RoundedCornerShape(10.dp)).padding(12.dp), maxLines = 3, overflow = TextOverflow.Ellipsis) }
                if (failure != null) item { Text("Error: " + failure, color = Red, modifier = Modifier.fillMaxWidth(), maxLines = 5, softWrap = true, overflow = TextOverflow.Ellipsis) }
                when (section) {
                    Section.HOME -> {
                        item {
                            val actionToday = LocalDate.now().toString()
                            val actionDemandByProduct = productDemand.associate { it.productId to it.soldMilliUnits }
                            val actionLowStockCount = products.count { product ->
                                product.active && (
                                    isOutOfStock(product.stockMilliUnits) ||
                                        run {
                                            val sold = actionDemandByProduct[product.id] ?: 0L
                                            sold > 0L && isBelowReorderPoint(
                                                sold, product.stockMilliUnits, product.leadTimeDays, product.safetyStockDays
                                            )
                                        }
                                    )
                            }
                            val actionReceivablesOverdue = dashboardReceivablesAging.count { receivable ->
                                receivable.balanceCents > 0L && receivable.overdueDays > 0
                            }
                            val actionReceivablesDueToday = dashboardReceivablesAging.count { receivable ->
                                receivable.balanceCents > 0L && receivable.overdueDays == 0 && receivable.dueDate?.take(10) == actionToday
                            }
                            val actionReceivablesDueTomorrow = dashboardReceivablesAging.count { receivable ->
                                receivable.balanceCents > 0L && receivable.dueDate?.take(10) == LocalDate.now().plusDays(1).toString()
                            }
                            val actionReceivablesDueInThreeDays = dashboardReceivablesAging.count { receivable ->
                                receivable.balanceCents > 0L && receivable.dueDate?.take(10) == LocalDate.now().plusDays(3).toString()
                            }
                            val actionPayablesOverdue = dashboardPayablesAging.count { payable ->
                                payable.balanceCents > 0L && payable.overdueDays > 0
                            }
                            val actionPayablesDueToday = dashboardPayablesAging.count { payable ->
                                payable.balanceCents > 0L && payable.overdueDays == 0 && payable.dueDate?.take(10) == actionToday
                            }
                            val actionPayablesDueTomorrow = dashboardPayablesAging.count { payable ->
                                payable.balanceCents > 0L && payable.dueDate?.take(10) == LocalDate.now().plusDays(1).toString()
                            }
                            val actionPayablesDueInThreeDays = dashboardPayablesAging.count { payable ->
                                payable.balanceCents > 0L && payable.dueDate?.take(10) == LocalDate.now().plusDays(3).toString()
                            }
                            val actionTotalCount = actionLowStockCount + actionReceivablesOverdue +
                                actionReceivablesDueToday + actionReceivablesDueTomorrow + actionReceivablesDueInThreeDays +
                                actionPayablesOverdue + actionPayablesDueToday + actionPayablesDueTomorrow + actionPayablesDueInThreeDays
                            val actionHasOverdue = actionReceivablesOverdue + actionPayablesOverdue > 0
                            val actionStatusColor = when {
                                actionHasOverdue -> Red
                                actionTotalCount > 0 -> Gold
                                else -> Green
                            }
                            Card(
                                modifier = Modifier.fillMaxWidth(),
                                shape = RoundedCornerShape(20.dp),
                                colors = CardDefaults.cardColors(containerColor = Color.Transparent),
                                border = androidx.compose.foundation.BorderStroke(
                                    1.dp,
                                    actionStatusColor.copy(alpha = 0.55f)
                                ),
                                elevation = CardDefaults.cardElevation(defaultElevation = 4.dp)
                            ) {
                                Column(
                                    Modifier.fillMaxWidth().background(
                                        androidx.compose.ui.graphics.Brush.linearGradient(
                                            listOf(Color(0xFF10294A), Color(0xFF101B3A), Color(0xFF171638))
                                        )
                                    ).padding(16.dp),
                                    verticalArrangement = Arrangement.spacedBy(11.dp)
                                ) {
                                    Row(
                                        Modifier.fillMaxWidth(),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                                    ) {
                                        Icon(
                                            Icons.Filled.NotificationsActive,
                                            contentDescription = null,
                                            tint = actionStatusColor,
                                            modifier = Modifier.size(23.dp)
                                        )
                                        Column(Modifier.weight(1f)) {
                                            Text("Centro de acción", color = Color.White, fontSize = 17.sp, fontWeight = FontWeight.ExtraBold)
                                            Text("Lo que requiere tu atención hoy", color = Muted, fontSize = 11.sp)
                                        }
                                        Text(
                                            when {
                                                actionHasOverdue -> "VENCIDO"
                                                actionTotalCount > 0 -> "PENDIENTE"
                                                else -> "AL DÍA"
                                            },
                                            color = actionStatusColor,
                                            fontSize = 10.sp,
                                            fontWeight = FontWeight.Bold
                                        )
                                    }
                                    if (actionTotalCount == 0) {
                                        Row(
                                            Modifier.fillMaxWidth().background(Color(0xFF123D35), RoundedCornerShape(13.dp)).padding(12.dp),
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.spacedBy(9.dp)
                                        ) {
                                            Icon(Icons.Filled.CheckCircle, contentDescription = null, tint = Green)
                                            Text("Todo al día en tu negocio", color = Color.White, fontWeight = FontWeight.SemiBold, fontSize = 13.sp)
                                        }
                                    } else {
                                        if (actionLowStockCount > 0) {
                                            Row(
                                                Modifier.fillMaxWidth()
                                                    .clip(RoundedCornerShape(13.dp))
                                                    .background(Color(0xFF3A2B22))
                                                    .clickable { section = Section.PRODUCTS }
                                                    .padding(12.dp),
                                                verticalAlignment = Alignment.CenterVertically,
                                                horizontalArrangement = Arrangement.spacedBy(10.dp)
                                            ) {
                                                Icon(Icons.Filled.Inventory2, contentDescription = null, tint = Gold)
                                                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                                    Text("$actionLowStockCount productos necesitan reposición", color = Color.White, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
                                                    Text("Incluye agotados y productos bajo el punto de reposición", color = Muted, fontSize = 10.sp)
                                                }
                                                Icon(Icons.Filled.ChevronRight, contentDescription = "Abrir inventario", tint = Gold)
                                            }
                                        }
                                        if (actionReceivablesOverdue > 0) {
                                            Row(
                                                Modifier.fillMaxWidth().clip(RoundedCornerShape(13.dp))
                                                    .background(Color(0xFF48262C))
                                                    .clickable { section = Section.RECEIVABLES }
                                                    .padding(12.dp),
                                                verticalAlignment = Alignment.CenterVertically,
                                                horizontalArrangement = Arrangement.spacedBy(10.dp)
                                            ) {
                                                Icon(Icons.Filled.Warning, contentDescription = null, tint = Red)
                                                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                                    Text("$actionReceivablesOverdue cuentas por cobrar vencidas", color = Color.White, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
                                                    Text("Revisa los saldos atrasados de tus clientes", color = Muted, fontSize = 10.sp)
                                                }
                                                Icon(Icons.Filled.ChevronRight, contentDescription = "Abrir cuentas por cobrar", tint = Red)
                                            }
                                        }
                                        if (actionPayablesOverdue > 0) {
                                            Row(
                                                Modifier.fillMaxWidth().clip(RoundedCornerShape(13.dp))
                                                    .background(Color(0xFF48262C))
                                                    .clickable { section = Section.PAYABLES }
                                                    .padding(12.dp),
                                                verticalAlignment = Alignment.CenterVertically,
                                                horizontalArrangement = Arrangement.spacedBy(10.dp)
                                            ) {
                                                Icon(Icons.Filled.Warning, contentDescription = null, tint = Red)
                                                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                                    Text("$actionPayablesOverdue cuentas por pagar vencidas", color = Color.White, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
                                                    Text("Revisa las obligaciones atrasadas con proveedores", color = Muted, fontSize = 10.sp)
                                                }
                                                Icon(Icons.Filled.ChevronRight, contentDescription = "Abrir cuentas por pagar", tint = Red)
                                            }
                                        }
                                        if (actionReceivablesDueToday > 0) {
                                            Row(
                                                Modifier.fillMaxWidth()
                                                    .clip(RoundedCornerShape(13.dp))
                                                    .background(Color(0xFF3A2B22))
                                                    .clickable { section = Section.RECEIVABLES }
                                                    .padding(12.dp),
                                                verticalAlignment = Alignment.CenterVertically,
                                                horizontalArrangement = Arrangement.spacedBy(10.dp)
                                            ) {
                                                Icon(Icons.Filled.EventAvailable, contentDescription = null, tint = Gold)
                                                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                                    Text("$actionReceivablesDueToday facturas por cobrar vencen hoy", color = Color.White, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
                                                    Text("Consulta los saldos pendientes de tus clientes", color = Muted, fontSize = 10.sp)
                                                }
                                                Icon(Icons.Filled.ChevronRight, contentDescription = "Abrir cuentas por cobrar", tint = Gold)
                                            }
                                        }
                                        if (actionPayablesDueToday > 0) {
                                            Row(
                                                Modifier.fillMaxWidth().clip(RoundedCornerShape(13.dp))
                                                    .background(Color(0xFF3A2B22))
                                                    .clickable { section = Section.PAYABLES }
                                                    .padding(12.dp),
                                                verticalAlignment = Alignment.CenterVertically,
                                                horizontalArrangement = Arrangement.spacedBy(10.dp)
                                            ) {
                                                Icon(Icons.Filled.EventAvailable, contentDescription = null, tint = Gold)
                                                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                                    Text("$actionPayablesDueToday cuentas por pagar vencen hoy", color = Color.White, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
                                                    Text("Consulta los pagos pendientes a proveedores", color = Muted, fontSize = 10.sp)
                                                }
                                                Icon(Icons.Filled.ChevronRight, contentDescription = "Abrir cuentas por pagar", tint = Gold)
                                            }
                                        }
                                        if (actionReceivablesDueTomorrow > 0) {
                                            Row(
                                                Modifier.fillMaxWidth().clip(RoundedCornerShape(13.dp))
                                                    .background(Color(0xFF3A2B22))
                                                    .clickable { section = Section.RECEIVABLES }
                                                    .padding(12.dp),
                                                verticalAlignment = Alignment.CenterVertically,
                                                horizontalArrangement = Arrangement.spacedBy(10.dp)
                                            ) {
                                                Icon(Icons.Filled.EventAvailable, contentDescription = null, tint = Gold)
                                                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                                    Text("$actionReceivablesDueTomorrow cuentas por cobrar vencen mañana", color = Color.White, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
                                                    Text("Prepara el seguimiento del cobro", color = Muted, fontSize = 10.sp)
                                                }
                                                Icon(Icons.Filled.ChevronRight, contentDescription = "Abrir cuentas por cobrar", tint = Gold)
                                            }
                                        }
                                        if (actionPayablesDueTomorrow > 0) {
                                            Row(
                                                Modifier.fillMaxWidth().clip(RoundedCornerShape(13.dp))
                                                    .background(Color(0xFF3A2B22))
                                                    .clickable { section = Section.PAYABLES }
                                                    .padding(12.dp),
                                                verticalAlignment = Alignment.CenterVertically,
                                                horizontalArrangement = Arrangement.spacedBy(10.dp)
                                            ) {
                                                Icon(Icons.Filled.EventAvailable, contentDescription = null, tint = Gold)
                                                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                                    Text("$actionPayablesDueTomorrow cuentas por pagar vencen mañana", color = Color.White, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
                                                    Text("Prepara los pagos pendientes", color = Muted, fontSize = 10.sp)
                                                }
                                                Icon(Icons.Filled.ChevronRight, contentDescription = "Abrir cuentas por pagar", tint = Gold)
                                            }
                                        }
                                        if (actionReceivablesDueInThreeDays > 0) {
                                            Row(
                                                Modifier.fillMaxWidth().clip(RoundedCornerShape(13.dp))
                                                    .background(Color(0xFF24364A))
                                                    .clickable { section = Section.RECEIVABLES }
                                                    .padding(12.dp),
                                                verticalAlignment = Alignment.CenterVertically,
                                                horizontalArrangement = Arrangement.spacedBy(10.dp)
                                            ) {
                                                Icon(Icons.Filled.Event, contentDescription = null, tint = Blue)
                                                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                                    Text("$actionReceivablesDueInThreeDays cuentas por cobrar vencen en 3 días", color = Color.White, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
                                                    Text("Aviso preventivo para dar seguimiento a tus clientes", color = Muted, fontSize = 10.sp)
                                                }
                                                Icon(Icons.Filled.ChevronRight, contentDescription = "Abrir cuentas por cobrar", tint = Blue)
                                            }
                                        }
                                        if (actionPayablesDueInThreeDays > 0) {
                                            Row(
                                                Modifier.fillMaxWidth().clip(RoundedCornerShape(13.dp))
                                                    .background(Color(0xFF24364A))
                                                    .clickable { section = Section.PAYABLES }
                                                    .padding(12.dp),
                                                verticalAlignment = Alignment.CenterVertically,
                                                horizontalArrangement = Arrangement.spacedBy(10.dp)
                                            ) {
                                                Icon(Icons.Filled.Event, contentDescription = null, tint = Blue)
                                                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                                    Text("$actionPayablesDueInThreeDays cuentas por pagar vencen en 3 días", color = Color.White, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
                                                    Text("Aviso preventivo para organizar pagos a proveedores", color = Muted, fontSize = 10.sp)
                                                }
                                                Icon(Icons.Filled.ChevronRight, contentDescription = "Abrir cuentas por pagar", tint = Blue)
                                            }
                                        }
                                    }
                                }
                            }
                        }
                        item {
                            Card(
                                modifier = Modifier.fillMaxWidth(),
                                shape = RoundedCornerShape(18.dp),
                                colors = CardDefaults.cardColors(containerColor = Color.Transparent),
                                border = androidx.compose.foundation.BorderStroke(1.dp, Color(0xFF08DFFF).copy(alpha = 0.42f)),
                                elevation = CardDefaults.cardElevation(defaultElevation = 4.dp)
                            ) {
                                Row(
                                    Modifier.fillMaxWidth().background(
                                        androidx.compose.ui.graphics.Brush.horizontalGradient(
                                            listOf(Color(0xFF0B2B4D), Color(0xFF14234B), Color(0xFF211747))
                                        )
                                    ).padding(horizontal = 15.dp, vertical = 12.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                                ) {
                                    Box(
                                        Modifier.size(40.dp).background(
                                            androidx.compose.ui.graphics.Brush.linearGradient(
                                                listOf(Color(0xFF08DFFF).copy(alpha = 0.25f), Color(0xFF9B70FF).copy(alpha = 0.28f))
                                            ),
                                            RoundedCornerShape(12.dp)
                                        ),
                                        contentAlignment = Alignment.Center
                                    ) {
                                        Icon(Icons.Filled.AutoAwesome, contentDescription = null, tint = Color(0xFF08DFFF), modifier = Modifier.size(22.dp))
                                    }
                                    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                                        Text("Resumen de tu negocio", color = Color.White, fontSize = 17.sp, fontWeight = FontWeight.ExtraBold)
                                        Text("Indicadores de tus operaciones registradas", color = Color(0xFFC2D5EE), fontSize = 11.sp)
                                    }
                                    Box(Modifier.size(7.dp).background(Color(0xFF24E6A0), androidx.compose.foundation.shape.CircleShape))
                                }
                            }
                        }
                        item {
                            val today = LocalDate.now()
                            val todayKey = today.toString()
                            val receivableOverdue = dashboardReceivablesAging.filter { it.balanceCents > 0L && it.overdueDays > 0 }
                            val receivableUpcoming = dashboardReceivablesAging.filter {
                                it.balanceCents > 0L && it.dueDate?.take(10)?.let { due -> due >= todayKey } == true
                            }
                            val payableOverdue = dashboardPayablesAging.filter { it.balanceCents > 0L && it.overdueDays > 0 }
                            val payableUpcoming = dashboardPayablesAging.filter {
                                it.balanceCents > 0L && it.dueDate?.take(10)?.let { due -> due >= todayKey } == true
                            }
                            val pendingEntries = listOf(
                                Triple("Por cobrar", summary?.receivablesCents ?: 0L, Section.RECEIVABLES) to Pair(receivableOverdue.sumOf { it.balanceCents }, receivableUpcoming.sumOf { it.balanceCents }),
                                Triple("Por pagar", summary?.payablesCents ?: 0L, Section.PAYABLES) to Pair(payableOverdue.sumOf { it.balanceCents }, payableUpcoming.sumOf { it.balanceCents })
                            )
                            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                Text("Pendiente de gestionar", color = Color.White, fontSize = 16.sp, fontWeight = FontWeight.Bold)
                                Text("Tus cobros y compromisos, reunidos en una sola vista.", color = Muted, fontSize = 11.sp)
                                if (wideLayout) {
                                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                                        pendingEntries.forEach { (main, breakdown) ->
                                            PendingManagementCard(
                                                title = main.first,
                                                amount = main.second,
                                                destination = main.third,
                                                overdue = breakdown.first,
                                                upcoming = breakdown.second,
                                                modifier = Modifier.weight(1f),
                                                onClick = { section = main.third }
                                            )
                                        }
                                    }
                                } else {
                                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                        pendingEntries.forEach { (main, breakdown) ->
                                            PendingManagementCard(
                                                title = main.first,
                                                amount = main.second,
                                                destination = main.third,
                                                overdue = breakdown.first,
                                                upcoming = breakdown.second,
                                                modifier = Modifier.fillMaxWidth(),
                                                onClick = { section = main.third }
                                            )
                                        }
                                    }
                                }
                            }
                        }
                        item {
                            val activeProducts = products.filter { it.active }
                            val outOfStockCount = activeProducts.count { isOutOfStock(it.stockMilliUnits) }
                            val compactDashboardMetrics = LocalConfiguration.current.screenWidthDp < 400
                            val firstRow = listOf(
                                Triple("Ventas de hoy", summary?.let { money(it.salesTodayCents) } ?: "—", Color(0xFF08CFFF)),
                                Triple("Ganancia bruta", profit?.takeIf { it.profitReliable }?.let { money(it.grossProfitCents) } ?: "No disponible", Color(0xFF24E6A0))
                            )
                            Column(verticalArrangement = Arrangement.spacedBy(9.dp)) {
                                Row(horizontalArrangement = Arrangement.spacedBy(9.dp)) {
                                    firstRow.forEach { (label, value, accent) ->
                                        Metric(label, value, Modifier.weight(1f), accent, compact = compactDashboardMetrics)
                                    }
                                }
                                Row(horizontalArrangement = Arrangement.spacedBy(9.dp)) {
                                    Metric("Efectivo disponible", report?.let { money(it.cashAvailableCents) } ?: "—", Modifier.weight(1f), Blue, compact = true)
                                    Metric("Banco disponible", bankBalanceSnapshot?.let { money(it.availableCents) } ?: "—", Modifier.weight(1f), Green, compact = true)
                                }
                                Row(horizontalArrangement = Arrangement.spacedBy(9.dp)) {
                                    Metric(
                                        "Compras del mes",
                                        money(monthlyPurchaseHistory.firstOrNull { it.month == LocalDate.now().toString().take(7) }?.totalCents ?: 0L),
                                        Modifier.fillMaxWidth(),
                                        Gold,
                                        compact = true
                                    )
                                }
                            }
                        }
                        item {
                            val activeProducts = products.filter { it.active }
                            val demandByProduct = productDemand.associate { it.productId to it.soldMilliUnits }
                            val lowStock = activeProducts.filter { product ->
                                !isOutOfStock(product.stockMilliUnits) && run {
                                    val sold = demandByProduct[product.id] ?: 0L
                                    sold > 0L && isBelowReorderPoint(
                                        sold, product.stockMilliUnits, product.leadTimeDays, product.safetyStockDays
                                    )
                                }
                            }
                            val outOfStock = activeProducts.count { isOutOfStock(it.stockMilliUnits) }
                            val available = activeProducts.count { it.stockMilliUnits > 0L }
                            val notEvaluated = activeProducts.count {
                                it.stockMilliUnits > 0L && (demandByProduct[it.id] ?: 0L) <= 0L
                            }
                            val evaluatedProductCount = activeProducts.size - notEvaluated
                            val inventoryHealth = calculateInventoryHealth(
                                activeProducts.size, lowStock.size, outOfStock, notEvaluated
                            )
                            val healthPercent = inventoryHealth.healthyPercent
                            val healthValue = if (evaluatedProductCount == 0) "—" else "$healthPercent%"
                            val availabilityPercent = calculateInventoryAvailabilityPercent(
                                activeProducts.size, available
                            )
                            val availabilityValue = if (activeProducts.isEmpty()) "—" else "$availabilityPercent%"
                            var showInventoryDetails by rememberSaveable { mutableStateOf(false) }
                            Card(
                                shape = RoundedCornerShape(22.dp),
                                colors = CardDefaults.cardColors(containerColor = Panel),
                                border = androidx.compose.foundation.BorderStroke(1.dp, Color(0xFF13CFFF).copy(alpha = 0.5f))
                            ) {
                                Column(
                                    Modifier.fillMaxWidth().background(
                                        androidx.compose.ui.graphics.Brush.linearGradient(
                                            listOf(Color(0xFF0B2450), Color(0xFF07152E), Color(0xFF101B3A))
                                        )
                                    ).padding(16.dp),
                                    verticalArrangement = Arrangement.spacedBy(14.dp)
                                ) {
                                    Row(
                                        Modifier.fillMaxWidth(),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.SpaceBetween
                                    ) {
                                        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                            Text("Estado del inventario", color = Color.White, fontSize = 18.sp, fontWeight = FontWeight.Bold)
                                            Text("Productos con existencia positiva", color = Muted, fontSize = 12.sp)
                                        }
                                        Column(horizontalAlignment = Alignment.End) {
                                            Text(availabilityValue, color = Blue, fontSize = 27.sp, fontWeight = FontWeight.ExtraBold)
                                            Text("disponibilidad", color = Muted, fontSize = 12.sp)
                                            Text(
                                                "Salud de reposición: $healthValue · ${inventoryHealth.healthyProducts}/$evaluatedProductCount saludables",
                                                color = Muted, fontSize = 11.sp, maxLines = 2, softWrap = true,
                                                textAlign = androidx.compose.ui.text.style.TextAlign.End
                                            )
                                        }
                                    }
                                    Text(
                                        "Con existencia: $available de ${activeProducts.size} productos · Agotados: $outOfStock",
                                        color = Muted,
                                        fontSize = 12.sp
                                    )
                                    TextButton(
                                        onClick = { showInventoryDetails = !showInventoryDetails },
                                        modifier = Modifier.align(Alignment.End)
                                    ) {
                                        Text(
                                            if (showInventoryDetails) "Ocultar detalles" else "Ver detalles",
                                            color = Blue,
                                            fontWeight = FontWeight.SemiBold
                                        )
                                    }
                                    if (showInventoryDetails) {
                                    Box(
                                        Modifier.fillMaxWidth().height(9.dp)
                                            .background(Color(0xFF203B69), RoundedCornerShape(50))
                                    ) {
                                        if (evaluatedProductCount > 0 && healthPercent > 0) {
                                            Box(
                                                Modifier.fillMaxWidth(healthPercent / 100f).fillMaxHeight()
                                                    .background(
                                                        androidx.compose.ui.graphics.Brush.horizontalGradient(listOf(Color(0xFF16D9FF), Color(0xFF25E69A))),
                                                        RoundedCornerShape(50)
                                                    )
                                            )
                                        }
                                    }
                                    if (notEvaluated > 0) {
                                        Text(
                                            "$notEvaluated productos con existencia no tienen ventas netas registradas en los últimos 90 días; su nivel de reposición aún no se puede evaluar.",
                                            color = Muted,
                                            fontSize = 11.sp
                                        )
                                    }
                                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                        Column(
                                            Modifier.weight(1f).background(Color(0xFF123D3A), RoundedCornerShape(14.dp)).padding(10.dp),
                                            verticalArrangement = Arrangement.spacedBy(3.dp)
                                        ) {
                                            Text("$available", color = Green, fontSize = 21.sp, fontWeight = FontWeight.Bold)
                                            Text("Con existencia", color = Color(0xFFD4E8E4), fontSize = 12.sp)
                                        }
                                        Column(
                                            Modifier.weight(1f).background(Color(0xFF49351D), RoundedCornerShape(14.dp)).padding(10.dp),
                                            verticalArrangement = Arrangement.spacedBy(3.dp)
                                        ) {
                                            Text("${lowStock.size}", color = Gold, fontSize = 21.sp, fontWeight = FontWeight.Bold)
                                            Text("Stock bajo", color = Color(0xFFFFE2B8), fontSize = 12.sp)
                                        }
                                        Column(
                                            Modifier.weight(1f).background(Color(0xFF482432), RoundedCornerShape(14.dp)).padding(10.dp),
                                            verticalArrangement = Arrangement.spacedBy(3.dp)
                                        ) {
                                            Text("$outOfStock", color = Red, fontSize = 21.sp, fontWeight = FontWeight.Bold)
                                            Text("Agotados", color = Color(0xFFFFD4DC), fontSize = 12.sp)
                                        }
                                    }
                                    if (lowStock.isNotEmpty()) {
                                        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                            Text("Productos que requieren revisión", color = Color.White, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
                                            Text(
                                                "Se identifican según la demanda y el punto de reposición de cada producto.",
                                                color = Muted,
                                                fontSize = 12.sp
                                            )
                                            lowStock.take(3).forEach { product ->
                                                Row(
                                                    Modifier.fillMaxWidth().background(Color(0xFF18294A), RoundedCornerShape(10.dp)).padding(horizontal = 11.dp, vertical = 9.dp),
                                                    verticalAlignment = Alignment.CenterVertically,
                                                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                                                ) {
                                                    Box(Modifier.size(7.dp).background(Gold, RoundedCornerShape(50)))
                                                    Text(product.name, color = Color(0xFFEAF4FF), fontSize = 13.sp, modifier = Modifier.weight(1f), maxLines = 2, softWrap = true, overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis)
                                                    Text("Revisar", color = Gold, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                                                }
                                            }
                                            if (lowStock.size > 3) {
                                                Text("+ ${lowStock.size - 3} productos más", color = Muted, fontSize = 12.sp)
                                            }
                                        }
                                    } else {
                                        Text(
                                            "No hay productos con stock bajo según sus puntos de reposición.",
                                            color = Green,
                                            fontSize = 12.sp
                                        )
                                    }
                                    }
                                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                                        TextButton(onClick = { section = Section.PRODUCTS }) {
                                            Text("Abrir inventario  →", color = Blue, fontWeight = FontWeight.Bold, maxLines = 1, softWrap = false, overflow = TextOverflow.Ellipsis)
                                        }
                                    }
                                }
                            }
                        }
                        item {
                            Card(
                                shape = RoundedCornerShape(22.dp),
                                colors = CardDefaults.cardColors(containerColor = Panel),
                                border = androidx.compose.foundation.BorderStroke(1.dp, Color(0xFF8C55FF).copy(alpha = 0.45f))
                            ) {
                                Column(Modifier.fillMaxWidth().background(
                                    androidx.compose.ui.graphics.Brush.linearGradient(listOf(Color(0xFF071A35), Color(0xFF15143A), Color(0xFF09213D)))
                                ).padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                                    Row(
                                        Modifier.fillMaxWidth(),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(11.dp)
                                    ) {
                                        Box(
                                            Modifier.size(39.dp).background(
                                                androidx.compose.ui.graphics.Brush.linearGradient(
                                                    listOf(Color(0xFF8C55FF).copy(alpha = 0.34f), Color(0xFF08DFFF).copy(alpha = 0.18f))
                                                ),
                                                RoundedCornerShape(12.dp)
                                            ),
                                            contentAlignment = Alignment.Center
                                        ) {
                                            Icon(Icons.Filled.Insights, contentDescription = null, tint = Color(0xFFB99AFF), modifier = Modifier.size(22.dp))
                                        }
                                        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                                            Text("Resumen financiero", color = Color.White, fontSize = 17.sp, fontWeight = FontWeight.Bold)
                                            Text("Ventas y compras · últimos 6 meses", color = Muted, fontSize = 12.sp)
                                        }
                                        Text("6M", color = Color(0xFFB99AFF), fontSize = 11.sp, fontWeight = FontWeight.ExtraBold,
                                            modifier = Modifier.background(Color(0xFF8C55FF).copy(alpha = 0.16f), RoundedCornerShape(8.dp)).padding(horizontal = 9.dp, vertical = 5.dp))
                                    }
                                    val salesByMonth = monthlySalesHistory.associateBy { it.month }
                                    val purchasesByMonth = monthlyPurchaseHistory.associateBy { it.month }
                                    val months = (5 downTo 0).map { LocalDate.now().withDayOfMonth(1).minusMonths(it.toLong()).toString().take(7) }
                                    val salesValues = months.map { salesByMonth[it]?.totalCents ?: 0L }
                                    val purchaseValues = months.map { purchasesByMonth[it]?.totalCents ?: 0L }
                                    PrimordiaSynFinancialChart(months, salesValues, purchaseValues)
                                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceEvenly) {
                                        Text("● Ventas", color = Blue, fontSize = 12.sp, fontWeight = FontWeight.Bold)
                                        Text("● Compras", color = Gold, fontSize = 12.sp, fontWeight = FontWeight.Bold)
                                    }
                                }
                            }
                        }
                        item {
                            Row(
                                modifier = Modifier.fillMaxWidth()
                                    .background(
                                        Brush.horizontalGradient(
                                            listOf(Color(0xFF0B2948), Color(0xFF142044), Color(0xFF17183B))
                                        ),
                                        RoundedCornerShape(15.dp)
                                    )
                                    .border(1.dp, Color(0xFF54C7FF).copy(alpha = 0.28f), RoundedCornerShape(15.dp))
                                    .padding(horizontal = 13.dp, vertical = 10.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(11.dp)
                            ) {
                                Box(
                                    Modifier.size(36.dp).background(
                                        Brush.linearGradient(
                                            listOf(Color(0xFF54C7FF).copy(alpha = 0.30f), Color(0xFF7898FF).copy(alpha = 0.12f))
                                        ),
                                        RoundedCornerShape(11.dp)
                                    ),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Icon(Icons.Filled.DashboardCustomize, contentDescription = null, tint = Color(0xFF70DFFF), modifier = Modifier.size(21.dp))
                                }
                                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                    Text("Accesos rápidos", color = Color.White, fontSize = 16.sp, fontWeight = FontWeight.ExtraBold)
                                    Text("Tus módulos principales, a un toque", color = Muted, fontSize = 11.sp)
                                }
                                Icon(Icons.Filled.Bolt, contentDescription = null, tint = Color(0xFFFFC15A), modifier = Modifier.size(19.dp))
                            }
                            val shortcuts = listOf(
                                Triple("Nueva venta", Icons.Filled.AddShoppingCart, Section.SALES),
                                Triple("Nueva compra", Icons.Filled.ShoppingBag, Section.PURCHASES),
                                Triple("Inventario", Icons.Filled.Inventory, Section.PRODUCTS),
                                Triple("Servicios", Icons.Filled.Build, Section.SERVICES),
                                Triple("Agenda", Icons.Filled.EventAvailable, Section.AGENDA),
                                Triple("Producción propia", Icons.Filled.Factory, Section.PRODUCTION),
                                Triple("Reportes", Icons.Filled.Assessment, Section.REPORTS),
                                Triple("Clientes", Icons.Filled.People, Section.CUSTOMERS),
                                Triple("Proveedores", Icons.Filled.Store, Section.SUPPLIERS),
                                Triple("Por cobrar", Icons.Filled.AttachMoney, Section.RECEIVABLES),
                                Triple("Por pagar", Icons.Filled.Payment, Section.PAYABLES),
                                Triple("Gastos", Icons.Filled.ReceiptLong, Section.EXPENSES),
                                Triple("Devoluciones", Icons.Filled.Refresh, Section.RETURNS),
                                Triple("Devoluciones a proveedor", Icons.Filled.AssignmentReturn, Section.PURCHASE_RETURNS),
                                Triple("Flujo de efectivo", Icons.Filled.AccountBalanceWallet, Section.CASH_FLOW)
                            )
                            var showAllShortcuts by remember { mutableStateOf(false) }
                            val shortcutScreenWidth = LocalConfiguration.current.screenWidthDp
                            val shortcutColumns = when {
                                shortcutScreenWidth < 400 -> 2
                                shortcutScreenWidth >= 1100 -> 4
                                else -> 3
                            }
                            val availableShortcuts = shortcuts.filter { shortcut ->
                                when (shortcut.third) {
                                    Section.SERVICES -> moduleFeatureSettings?.servicesEnabled == true
                                    Section.AGENDA -> moduleFeatureSettings?.agendaEnabled == true
                                    Section.PRODUCTION -> businessProfile.productionModuleEnabled
                                    else -> true
                                }
                            }
                            val initialShortcutCount = if (moduleFeatureSettings?.agendaEnabled == true || businessProfile.productionModuleEnabled) 6 else 4
                            val visibleShortcuts = if (showAllShortcuts) availableShortcuts else availableShortcuts.take(initialShortcutCount)
                            visibleShortcuts.chunked(shortcutColumns).forEach { group ->
                                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(9.dp)) {
                                    group.forEach { (label, symbol, destination) ->
                                        ModuleShortcut(label, symbol, Modifier.weight(1f)) { section = destination }
                                    }
                                    repeat(shortcutColumns - group.size) { Spacer(Modifier.weight(1f)) }
                                }
                            }
                            TextButton(onClick = { showAllShortcuts = !showAllShortcuts }, modifier = Modifier.fillMaxWidth()) {
                                Text(if (showAllShortcuts) "Mostrar menos accesos" else "Ver todos los módulos", color = Blue, fontWeight = FontWeight.SemiBold)
                                Icon(if (showAllShortcuts) Icons.Filled.ExpandLess else Icons.Filled.ExpandMore, contentDescription = null, tint = Blue)
                            }
                        }
                        item {
                            Card(
                                shape = RoundedCornerShape(20.dp),
                                colors = CardDefaults.cardColors(containerColor = Panel),
                                border = androidx.compose.foundation.BorderStroke(1.dp, Blue.copy(alpha = 0.3f))
                            ) {
                                Column(Modifier.fillMaxWidth().background(
                                    androidx.compose.ui.graphics.Brush.linearGradient(listOf(Color(0xFF102C50), Color(0xFF17183D), Color(0xFF09172F)))
                                ).padding(15.dp), verticalArrangement = Arrangement.spacedBy(9.dp)) {
                                    Text("Últimos movimientos", color = Color.White, fontSize = 16.sp, fontWeight = FontWeight.Bold)
                                    if (recentActivities.isEmpty()) {
                                        Text("Todavía no hay actividades registradas.", color = Muted, fontSize = 12.sp)
                                    } else {
                                        var expandedActivityGroups by remember { mutableStateOf(emptySet<String>()) }
                                        val groupedActivities = recentActivities.take(10).groupBy { activity ->
                                            val type = activity.operationType.lowercase(Locale.ROOT)
                                            when {
                                                "venta" in type -> "Ventas"
                                                "compra" in type -> "Compras"
                                                "cobro" in type || "abono" in type || "pago" in type -> "Cobros y pagos"
                                                "gasto" in type -> "Gastos"
                                                "devolución" in type || "devolucion" in type -> "Devoluciones"
                                                "inventario" in type || "stock" in type -> "Inventario"
                                                else -> "Otros movimientos"
                                            }
                                        }
                                        groupedActivities.forEach { (groupName, groupActivities) ->
                                            val visibleActivities = groupActivities.take(5)
                                            val isExpanded = groupName in expandedActivityGroups
                                            Row(
                                                Modifier.fillMaxWidth().background(
                                                    androidx.compose.ui.graphics.Brush.horizontalGradient(
                                                        listOf(Blue.copy(alpha = 0.13f), Color(0xFF17183D).copy(alpha = 0.72f))
                                                    ),
                                                    RoundedCornerShape(13.dp)
                                                ).padding(horizontal = 11.dp, vertical = 8.dp),
                                                horizontalArrangement = Arrangement.SpaceBetween,
                                                verticalAlignment = Alignment.CenterVertically
                                            ) {
                                                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                                    Text(groupName, color = Color.White, fontSize = 14.sp, fontWeight = FontWeight.Bold, maxLines = 2, overflow = TextOverflow.Ellipsis)
                                                    Text("${visibleActivities.size} movimiento(s) reciente(s)", color = Muted, fontSize = 12.sp)
                                                }
                                                TextButton(onClick = {
                                                    expandedActivityGroups = if (isExpanded) expandedActivityGroups - groupName else expandedActivityGroups + groupName
                                                }) {
                                                    Text(if (isExpanded) "Ocultar" else "Ver", color = Blue, fontSize = 12.sp, maxLines = 1, softWrap = false, overflow = TextOverflow.Ellipsis)
                                                    Icon(
                                                        if (isExpanded) Icons.Filled.ExpandLess else Icons.Filled.ExpandMore,
                                                        contentDescription = if (isExpanded) "Contraer $groupName" else "Expandir $groupName",
                                                        tint = Blue,
                                                        modifier = Modifier.size(18.dp)
                                                    )
                                                }
                                            }
                                            if (isExpanded) {
                                                visibleActivities.forEach { activity ->
                                                    val amountLabel = if (activity.operationType.startsWith("Ajuste de inventario")) currencyDetails(activity.details, BusinessCurrency.code) else money(kotlin.math.abs(activity.amountCents))
                                                    val movementLabel = when {
                                                        activity.cashImpactCents > 0L -> " · Entrada de efectivo"
                                                        activity.cashImpactCents < 0L -> " · Salida de efectivo"
                                                        else -> ""
                                                    }
                                                    Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
                                                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                                                            Text(activity.operationType, color = Color.White, fontSize = 13.sp, fontWeight = FontWeight.SemiBold, modifier = Modifier.weight(1f), maxLines = 2, overflow = TextOverflow.Ellipsis)
                                                            Text(amountLabel, color = if (activity.operationType.startsWith("Anulación")) Red else Blue, fontSize = 13.sp, fontWeight = FontWeight.Bold, maxLines = 1, softWrap = false)
                                                        }
                                                        Text(activity.counterparty + " · " + activity.occurredAt.take(16) + movementLabel, color = Muted, fontSize = 12.sp, maxLines = 2, overflow = TextOverflow.Ellipsis)
                                                        if (activity.details.isNotBlank() && !activity.operationType.startsWith("Ajuste de inventario")) {
                                                            Text(currencyDetails(activity.details, BusinessCurrency.code), color = Muted.copy(alpha = 0.88f), fontSize = 12.sp, maxLines = 2, overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis)
                                                        }
                                                    }
                                                    HorizontalDivider(color = Blue.copy(alpha = 0.12f))
                                                }
                                                if (groupActivities.size > visibleActivities.size) {
                                                    Text("Se muestran 5 de los ${groupActivities.size} movimientos disponibles en este resumen.", color = Muted, fontSize = 12.sp)
                                                }
                                            }
                                        }
                                    }
                                }
                            }
                        }
                        item {
                            val predicted = forecast
                            PanelCard(
                                "Predicción de ventas",
                                if (predicted == null) "Aún no hay tres meses de ventas registrados. La predicción aparecerá cuando exista historial suficiente."
                                else "Próximo mes: ${money(predicted.expectedCents)} · rango orientativo ${money(predicted.lowerBoundCents)}–${money(predicted.upperBoundCents)}. Calculado con los últimos ${predicted.monthsUsed} meses; no es una garantía."
                            )
                        }
                        item {
                            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                Metric("Productos activos", products.count { it.active }.toString(), Modifier.weight(1f), Color(0xFFFFA62B), compact = true)
                                Metric("Clientes", customers.count { it.active }.toString(), Modifier.weight(1f), Color(0xFFAA68FF), compact = true)
                            }
                        }
                        item {
                            OutlinedButton(onClick = { refresh++ }, modifier = Modifier.fillMaxWidth(), colors = ButtonDefaults.outlinedButtonColors(contentColor = Blue)) {
                                Text("Actualizar resumen", maxLines = 1, softWrap = false, overflow = TextOverflow.Ellipsis)
                            }
                        }
                    }
                    Section.CUSTOMERS -> {
                        val normalizedCustomerFilter = customerFilter.trim().lowercase(Locale.ROOT)
                        val visibleCustomers = customers.filter { customer ->
                            val matchesStatus = when (customerStatusFilter) {
                                "ARCHIVED" -> !customer.active
                                "ALL" -> true
                                else -> customer.active
                            }
                            matchesStatus && (
                                normalizedCustomerFilter.isBlank() ||
                                    customer.name.lowercase(Locale.ROOT).contains(normalizedCustomerFilter) ||
                                    customer.document.orEmpty().lowercase(Locale.ROOT).contains(normalizedCustomerFilter) ||
                                    customer.phone.lowercase(Locale.ROOT).contains(normalizedCustomerFilter)
                            )
                        }
                        item { ReportSectionHeader("Directorio de clientes") }
                        item {
                            Card(
                                modifier = Modifier.fillMaxWidth(),
                                shape = RoundedCornerShape(16.dp),
                                colors = CardDefaults.cardColors(containerColor = Color(0xFF0D203D)),
                                border = androidx.compose.foundation.BorderStroke(1.dp, Color(0xFFFFB45C).copy(alpha = 0.42f))
                            ) {
                                Row(
                                    modifier = Modifier.fillMaxWidth().background(Brush.linearGradient(listOf(Color(0xFF173A5A), Color(0xFF142344), Color(0xFF261C46)))).padding(horizontal = 14.dp, vertical = 10.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.SpaceBetween
                                ) {
                                    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                        Text("Clientes", color = Color.White, fontWeight = FontWeight.Bold)
                                        Text("Registra un cliente cuando lo necesites.", color = Muted, fontSize = 12.sp)
                                    }
                                    TextButton(onClick = { customerEditorExpanded = !customerEditorExpanded }) {
                                        Text(if (customerEditorExpanded) "Cerrar" else "＋ Nuevo", color = Color(0xFFFFB45C), fontWeight = FontWeight.Bold)
                                    }
                                }
                            }
                        }
                        if (customerEditorExpanded) item {
                            CustomerEditor { name, doc, phone, address, openingBalance, openingBalanceDate ->
                                try {
                                    withContext(Dispatchers.IO) {
                                        val openingCents = if (openingBalance.isBlank()) 0L else cents(openingBalance)
                                        val openingDate = validateOpeningBalanceDate(openingCents, openingBalanceDate)
                                        database.gestionProDao().createCustomerWithOpeningBalance(CustomerEntity(
                                            id = UUID.randomUUID().toString(), name = name.trim(),
                                            document = doc.trim().ifBlank { null }, phone = phone.trim(),
                                            address = address.trim(), createdAt = LocalDateTime.now().toString(),
                                            openingBalanceCents = openingCents, openingBalanceAt = openingDate
                                        ))
                                    }
                                    message = "Cliente guardado."
                                    customerEditorExpanded = false
                                    refresh++
                                } catch (cancelled: kotlinx.coroutines.CancellationException) { throw cancelled }
catch (e: Exception) {
                                    message = if (e.message.orEmpty().contains("UNIQUE", true)) "El documento ya existe." else "No se pudo guardar. Verifica los datos."
                                    throw e
                                }
                            }
                        }
                        item {
                            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                Metric("Total", customers.size.toString(), Modifier.weight(1f), Color(0xFFFFB45C), compact = true)
                                Metric("Activos", customers.count { it.active }.toString(), Modifier.weight(1f), Color(0xFF35D4A0), compact = true)
                                Metric("Archivados", customers.count { !it.active }.toString(), Modifier.weight(1f), Color(0xFF8A9BB8), compact = true)
                            }
                            OutlinedTextField(
                                value = customerFilter,
                                onValueChange = { customerFilter = it },
                                label = { Text("Buscar cliente") },
                                placeholder = { Text("Nombre, documento o teléfono") },
                                singleLine = true,
                                trailingIcon = {
                                    if (customerFilter.isNotBlank()) {
                                        IconButton(onClick = { customerFilter = "" }) {
                                            Icon(Icons.Filled.Close, contentDescription = "Limpiar búsqueda", tint = Muted)
                                        }
                                    }
                                },
                                modifier = Modifier.fillMaxWidth(),
                                shape = RoundedCornerShape(14.dp),
                                colors = androidx.compose.material3.TextFieldDefaults.colors(
                                    focusedTextColor = Color.White,
                                    unfocusedTextColor = Color.White,
                                    focusedLabelColor = Color(0xFF08DFFF),
                                    unfocusedLabelColor = Muted,
                                    focusedIndicatorColor = Color(0xFF08DFFF),
                                    unfocusedIndicatorColor = Muted.copy(alpha = 0.55f),
                                    cursorColor = Color(0xFF08DFFF),
                                    focusedContainerColor = Navy.copy(alpha = 0.30f),
                                    unfocusedContainerColor = Navy.copy(alpha = 0.18f)
                                )
                            )
                        }
                        item {
                            FlowRow(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                verticalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                FilterChip(selected = customerStatusFilter == "ACTIVE", onClick = { customerStatusFilter = "ACTIVE" }, label = { Text("Activos (${customers.count { it.active }})") }, shape = RoundedCornerShape(12.dp), colors = FilterChipDefaults.filterChipColors(selectedContainerColor = Color(0xFF123B50), selectedLabelColor = Color.White, labelColor = Muted))
                                FilterChip(selected = customerStatusFilter == "ARCHIVED", onClick = { customerStatusFilter = "ARCHIVED" }, label = { Text("Archivados (${customers.count { !it.active }})") }, shape = RoundedCornerShape(12.dp), colors = FilterChipDefaults.filterChipColors(selectedContainerColor = Color(0xFF123B50), selectedLabelColor = Color.White, labelColor = Muted))
                                FilterChip(selected = customerStatusFilter == "ALL", onClick = { customerStatusFilter = "ALL" }, label = { Text("Todos (${customers.size})") }, shape = RoundedCornerShape(12.dp), colors = FilterChipDefaults.filterChipColors(selectedContainerColor = Color(0xFF123B50), selectedLabelColor = Color.White, labelColor = Muted))
                            }
                        }
                        item { Text("Mostrando ${visibleCustomers.size} de ${customers.size} clientes", color = Color.White, fontWeight = FontWeight.Bold) }
                        if (customers.isEmpty()) item { PanelCard("Sin clientes", "Todavía no hay clientes registrados.") }
                        else if (visibleCustomers.isEmpty()) item { PanelCard("Sin resultados", "No hay clientes que coincidan con la búsqueda.") }
                        items(visibleCustomers, key = { it.id }) { c ->
                            Column(verticalArrangement = Arrangement.spacedBy(5.dp)) {
                                PanelCard(c.name, "Documento: " + (c.document ?: "No indicado") + "\nTeléfono: " + c.phone + "\nDirección: " + c.address + if (c.active) "\nActivo" else "\nArchivado")
                                FlowRow(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                                    verticalArrangement = Arrangement.spacedBy(4.dp)
                                ) {
                                    TextButton(onClick = { editingCustomerId = c.id }, colors = ButtonDefaults.textButtonColors(contentColor = Color(0xFF08DFFF))) { Text("Editar", fontWeight = FontWeight.SemiBold, maxLines = 1, softWrap = false, overflow = TextOverflow.Ellipsis) }
                                    TextButton(
                                        onClick = { expandedCustomerStatementId = if (expandedCustomerStatementId == c.id) null else c.id },
                                        colors = ButtonDefaults.textButtonColors(contentColor = Blue)
                                    ) { Text(if (expandedCustomerStatementId == c.id) "Ocultar estado" else "Estado de cuenta", fontWeight = FontWeight.SemiBold, maxLines = 1, softWrap = false, overflow = TextOverflow.Ellipsis) }
                                    TextButton(
                                        enabled = c.phone.isNotBlank(),
                                        onClick = {
                                            try {
                                                val greeting = buildString {
                                                    append("Hola ${c.name}, te saludamos de parte de ${businessProfile.businessName.ifBlank { "PrimordiaSyn" }}.\n\n")
                                                    append("Queremos darte la bienvenida y agradecerte por permitirnos estar en contacto. Si necesitas información sobre nuestro negocio, horarios o atención, puedes escribirnos por este medio.\n")
                                                    if (businessProfile.whatsapp.isNotBlank()) append("WhatsApp del negocio: ${businessProfile.whatsapp}\n")
                                                    if (businessProfile.phone.isNotBlank()) append("Teléfono: ${businessProfile.phone}\n")
                                                    append("\n¡Gracias por preferirnos!")
                                                }
                                                openWhatsAppMessage(context, c.phone, greeting)
                                                failure = null
                                            } catch (cancelled: kotlinx.coroutines.CancellationException) { throw cancelled }
catch (error: Exception) { failure = error.message ?: "No se pudo abrir WhatsApp." }
                                        },
                                        colors = ButtonDefaults.textButtonColors(contentColor = Blue, disabledContentColor = Muted)
                                    ) { Text("Presentación del negocio", fontWeight = FontWeight.SemiBold, maxLines = 2, softWrap = true, overflow = TextOverflow.Ellipsis) }
                                    TextButton(
                                        enabled = c.phone.isNotBlank() && products.any { it.active },
                                        onClick = {
                                            try {
                                                val availableProducts = products.filter { it.active }.take(35)
                                                require(availableProducts.isNotEmpty()) {
                                                    "Agrega productos activos para compartir el catálogo."
                                                }
                                                val catalogMessage = buildString {
                                                    append("Hola ${c.name}, te saludamos de parte de ${businessProfile.businessName.ifBlank { "PrimordiaSyn" }}.\n\n")
                                                    append("Te compartimos nuestro catálogo actualizado para que puedas conocer los productos disponibles.\n\n")
                                                    append("CATÁLOGO DE PRODUCTOS\n")
                                                    availableProducts.forEachIndexed { index, product ->
                                                        append("${index + 1}. ${product.name} — ${money(product.priceCents)}")
                                                        if (product.description.isNotBlank()) append("\n   ${product.description.trim()}")
                                                        append("\n")
                                                    }
                                                    val remaining = products.count { it.active } - availableProducts.size
                                                    if (remaining > 0) append("\nY ${remaining} producto(s) más. Escríbenos para compartirte el catálogo completo.\n")
                                                    append("\nSi deseas información o hacer un pedido, estamos a tu disposición. ¡Gracias por preferirnos!")
                                                }
                                                require(catalogMessage.length <= 15000) {
                                                    "El catálogo es demasiado extenso para un solo mensaje. Reduce la cantidad de productos o comparte una selección."
                                                }
                                                openWhatsAppMessage(context, c.phone, catalogMessage)
                                                failure = null
                                            } catch (cancelled: kotlinx.coroutines.CancellationException) { throw cancelled }
catch (error: Exception) {
                                                failure = error.message ?: "No se pudo preparar el catálogo para WhatsApp."
                                            }
                                        },
                                        colors = ButtonDefaults.textButtonColors(contentColor = Blue, disabledContentColor = Muted)
                                    ) { Text("Catálogo", fontWeight = FontWeight.SemiBold, maxLines = 1, softWrap = false, overflow = TextOverflow.Ellipsis) }
                                    TextButton(
                                            colors = ButtonDefaults.textButtonColors(contentColor = if (c.active) Red else Color(0xFF35D4A0)),onClick = {
                                        transferScope.launch {
                                            try {
                                                withContext(Dispatchers.IO) { database.gestionProDao().setCustomerActive(c.id, !c.active) }
                                                message = if (c.active) "Cliente archivado; su historial se conserva." else "Cliente reactivado."
                                                refresh++
                                            } catch (cancelled: kotlinx.coroutines.CancellationException) { throw cancelled }
catch (error: Exception) { failure = error.message ?: "No se pudo actualizar el cliente." }
                                        }
                                    }) { Text(if (c.active) "Archivar" else "Reactivar", maxLines = 1, softWrap = false, overflow = TextOverflow.Ellipsis) }
                                }
                                if (expandedCustomerStatementId == c.id) {
                                    AccountStatementPanel(title = c.name, customerId = c.id, dao = database.gestionProDao(), refreshKey = refresh, onChanged = { refresh++ })
                                }
                            }
                        }
                    }
                    Section.SERVICES -> {
                        if (moduleFeatureSettings?.servicesEnabled == true) {
                            item { ServicesCatalogScreen(database.gestionProDao(), refresh) { refresh++ } }
                        }
                    }
                    Section.AGENDA -> {
                        val settings = moduleFeatureSettings
                        if (settings?.agendaEnabled == true) {
                            item { AgendaScreen(database.gestionProDao(), refresh, settings.agendaMode, settings.servicesEnabled) { refresh++ } }
                        }
                    }
                    Section.PRODUCTS -> {
                        item { ReportSectionHeader("Inventario y existencias") }
                        val normalizedProductFilter = productFilter.trim().lowercase(Locale.ROOT)
                        val visibleProducts = products.filter { product ->
                            val matchesStatus = when (productStatusFilter) {
                                "ARCHIVED" -> !product.active
                                "ALL" -> true
                                else -> product.active
                            }
                            matchesStatus && (
                                normalizedProductFilter.isBlank() ||
                                    product.name.lowercase(Locale.ROOT).contains(normalizedProductFilter) ||
                                    product.sku.lowercase(Locale.ROOT).contains(normalizedProductFilter) ||
                                    product.description.lowercase(Locale.ROOT).contains(normalizedProductFilter)
                            )
                        }
                        item { ReportSectionHeader("Ajustes e historial de inventario") }
                        item {
                            StockAdjustmentEditor(products.filter { it.active }, database.gestionProDao()) { productId, delta, reason, operationId ->
                                withContext(Dispatchers.IO) {
                                    database.gestionProDao().adjustStock(productId, delta, reason, LocalDateTime.now().toString(), operationId)
                                }
                                message = "Ajuste de inventario registrado."
                                refresh++
                            }
                        }
                        item {
                            Card(
                                modifier = Modifier.fillMaxWidth(),
                                shape = RoundedCornerShape(17.dp),
                                colors = CardDefaults.cardColors(containerColor = Color(0xFF081A34)),
                                border = androidx.compose.foundation.BorderStroke(1.dp, Color(0xFF35D4C5).copy(alpha = 0.58f)),
                                elevation = CardDefaults.cardElevation(defaultElevation = 4.dp)
                            ) {
                                Row(
                                    Modifier.fillMaxWidth()
                                        .background(
                                            Brush.linearGradient(
                                                listOf(Color(0xFF123B4A), Color(0xFF10294A), Color(0xFF111A39))
                                            )
                                        )
                                        .padding(horizontal = 13.dp, vertical = 11.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                                ) {
                                    Box(
                                        Modifier.size(38.dp)
                                            .background(Color(0xFF35D4C5).copy(alpha = 0.17f), RoundedCornerShape(12.dp))
                                            .border(1.dp, Color(0xFF35D4C5).copy(alpha = 0.34f), RoundedCornerShape(12.dp)),
                                        contentAlignment = Alignment.Center
                                    ) {
                                        Icon(Icons.Filled.History, contentDescription = null, tint = Color(0xFF65E7D8), modifier = Modifier.size(21.dp))
                                    }
                                    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                        Text("Historial de movimientos", color = Color.White, fontWeight = FontWeight.ExtraBold, fontSize = 14.sp)
                                        Text("Entradas, salidas y ajustes de existencias", color = Color(0xFFC2D5E8), fontSize = 11.sp)
                                    }
                                    Surface(
                                        shape = RoundedCornerShape(10.dp),
                                        color = Color(0xFF35D4C5).copy(alpha = 0.15f),
                                        border = androidx.compose.foundation.BorderStroke(1.dp, Color(0xFF35D4C5).copy(alpha = 0.35f))
                                    ) {
                                        Text(
                                            stockMovementTotal.toString(),
                                            modifier = Modifier.padding(horizontal = 9.dp, vertical = 6.dp),
                                            color = Color(0xFF8AF0E5),
                                            fontWeight = FontWeight.Bold,
                                            fontSize = 12.sp
                                        )
                                    }
                                    TextButton(
                                        onClick = { inventoryHistoryExpanded = !inventoryHistoryExpanded },
                                        contentPadding = PaddingValues(horizontal = 5.dp, vertical = 6.dp)
                                    ) {
                                        Text(if (inventoryHistoryExpanded) "Ocultar" else "Ver", color = Color(0xFF65E7D8), fontWeight = FontWeight.Bold)
                                        Icon(
                                            if (inventoryHistoryExpanded) Icons.Filled.ExpandLess else Icons.Filled.ExpandMore,
                                            contentDescription = null,
                                            tint = Color(0xFF65E7D8),
                                            modifier = Modifier.size(18.dp)
                                        )
                                    }
                                }
                            }
                        }
                        if (inventoryHistoryExpanded) items(stockMovementHistory, key = { it.id }) { movement ->
                            val productName = products.firstOrNull { it.id == movement.productId }?.name ?: movement.productId.take(8)
                            val movementDetail = if (movement.movementType == "COST_ADJUSTMENT") {
                                "Costo promedio: " + money(movement.costBeforeCents ?: 0L) + " → " + money(movement.costAfterCents ?: 0L)
                            } else {
                                movement.movementType + " · " +
                                    (if (movement.direction == "IN") "+" else "−") +
                                    quantity(movement.quantityMilliUnits)
                            }
                            PanelCard(
                                productName,
                                movementDetail + " · " + movement.reference + "\n" +
                                    movement.createdAt.take(16) + " · " +
                                    quantity(movement.balanceBeforeMilliUnits) + " → " +
                                    quantity(movement.balanceAfterMilliUnits)
                            )
                        }
                        if (inventoryHistoryExpanded) item {
                            Row(
                                Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                OutlinedButton(
                                    onClick = { stockMovementPage = (stockMovementPage - 1).coerceAtLeast(0) },
                                    enabled = stockMovementPage > 0,
                                    modifier = Modifier.weight(1f)
                                ) { Text("Anterior", maxLines = 1, softWrap = false, overflow = TextOverflow.Ellipsis) }
                                Text(
                                    "Página ${stockMovementPage + 1} de ${maxOf(1, (stockMovementTotal + 29) / 30)}",
                                    color = Muted,
                                    fontSize = 12.sp
                                )
                                OutlinedButton(
                                    onClick = { stockMovementPage++ },
                                    enabled = (stockMovementPage + 1) * 30 < stockMovementTotal,
                                    modifier = Modifier.weight(1f)
                                ) { Text("Siguiente", maxLines = 1, softWrap = false, overflow = TextOverflow.Ellipsis) }
                            }
                        }
                        item { ReportSectionHeader("Catálogo de productos") }
                        item {
                            ProductEditor(
                                suppliers = suppliers,
                                products = products,
                                onExternalPickerStarted = onExternalPickerStarted,
                                onExternalPickerFinished = onExternalPickerFinished
                            ) { sku, additionalBarcodes, name, description, cost, price, stock, leadTimeDays, safetyStockDays, imageUri, supplierId ->
                                val productId = UUID.randomUUID().toString()
                                try {
                                    withContext(Dispatchers.IO) {
                                        if (imageUri != null) {
                                            ProductPhotoSharing.saveProductPhoto(context, productId, imageUri)
                                        }
                                        database.gestionProDao().createProductWithOpeningStock(ProductEntity(
                                            productId, sku.trim(), name.trim(),
                                            cents(cost), cents(price), milli(stock), true, LocalDateTime.now().toString(),
                                            leadTimeDays.toInt(), safetyStockDays.toInt(), description.trim(), supplierId
                                        ), additionalBarcodes)
                                        // Keep a camera capture available until the product transaction
                                        // succeeds; a failed save must remain retryable from this form.
                                        if (imageUri != null) {
                                            ProductPhotoSharing.deleteTemporaryCapture(context, imageUri)
                                        }
                                    }
                                    message = "Producto guardado con su descripción" + if (imageUri != null) " e imagen de referencia." else "."
                                    refresh++
                                } catch (cancelled: kotlinx.coroutines.CancellationException) { throw cancelled }
catch (e: Exception) {
                                    withContext(Dispatchers.IO) {
                                        // Roll back the product-owned copy, but retain a camera
                                        // capture so the user can retry saving this same form.
                                        ProductPhotoSharing.deleteProductPhoto(context, productId)
                                    }
                                    failure = if (e.message.orEmpty().contains("UNIQUE", true)) "El SKU ya está registrado." else e.message ?: "No se pudo guardar. Revisa importes y existencia."
                                    throw e
                                }
                            }
                        }
                        item {
                            BarcodeScanButton(
                                products = products,
                                dao = database.gestionProDao(),
                                onProductFound = {
                                    productFilter = it.sku
                                    productStatusFilter = if (it.active) "ACTIVE" else "ARCHIVED"
                                },
                                onUnknownCode = {
                                    productFilter = it
                                    productStatusFilter = "ALL"
                                }
                            )
                        }
                        item {
                            OutlinedTextField(
                                value = productFilter,
                                onValueChange = { productFilter = it },
                                label = { Text("Buscar producto") },
                                placeholder = { Text("Nombre, SKU o descripción") },
                                singleLine = true,
                                trailingIcon = {
                                    if (productFilter.isNotBlank()) {
                                        IconButton(onClick = { productFilter = "" }) {
                                            Icon(Icons.Filled.Close, contentDescription = "Limpiar búsqueda", tint = Muted)
                                        }
                                    }
                                },
                                modifier = Modifier.fillMaxWidth(),
                                shape = RoundedCornerShape(14.dp),
                                colors = androidx.compose.material3.TextFieldDefaults.colors(
                                    focusedTextColor = Color.White,
                                    unfocusedTextColor = Color.White,
                                    focusedLabelColor = Color(0xFF08DFFF),
                                    unfocusedLabelColor = Muted,
                                    focusedIndicatorColor = Color(0xFF08DFFF),
                                    unfocusedIndicatorColor = Muted.copy(alpha = 0.55f),
                                    cursorColor = Color(0xFF08DFFF),
                                    focusedContainerColor = Navy.copy(alpha = 0.30f),
                                    unfocusedContainerColor = Navy.copy(alpha = 0.18f)
                                )
                            )
                        }
                        item {
                            FlowRow(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                verticalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                FilterChip(
                                    selected = productStatusFilter == "ACTIVE",
                                    onClick = { productStatusFilter = "ACTIVE" },
                                    label = { Text("Activos (" + products.count { it.active } + ")") },
                                    shape = RoundedCornerShape(12.dp),
                                    colors = FilterChipDefaults.filterChipColors(selectedContainerColor = Color(0xFF123B50), selectedLabelColor = Color.White, labelColor = Muted)
                                )
                                FilterChip(
                                    selected = productStatusFilter == "ARCHIVED",
                                    onClick = { productStatusFilter = "ARCHIVED" },
                                    label = { Text("Archivados (" + products.count { !it.active } + ")") },
                                    shape = RoundedCornerShape(12.dp),
                                    colors = FilterChipDefaults.filterChipColors(selectedContainerColor = Color(0xFF123B50), selectedLabelColor = Color.White, labelColor = Muted)
                                )
                                FilterChip(
                                    selected = productStatusFilter == "ALL",
                                    onClick = { productStatusFilter = "ALL" },
                                    label = { Text("Todos (" + products.size + ")") },
                                    shape = RoundedCornerShape(12.dp),
                                    colors = FilterChipDefaults.filterChipColors(selectedContainerColor = Color(0xFF123B50), selectedLabelColor = Color.White, labelColor = Muted)
                                )
                            }
                        }
                        item { Text("Mostrando " + visibleProducts.size + " de " + products.size + " productos", color = Color.White, fontWeight = FontWeight.Bold) }
                        if (products.isEmpty()) item { PanelCard("Sin productos", "Todavía no hay productos registrados.") }
                        else if (visibleProducts.isEmpty()) item { PanelCard("Sin coincidencias", "No hay productos que coincidan con «$productFilter». Prueba con otro nombre o SKU.") }
                        items(visibleProducts, key = { it.id }) { p ->
                            Column(verticalArrangement = Arrangement.spacedBy(5.dp)) {
                                val soldLast90Days = productDemand.firstOrNull { it.productId == p.id }?.soldMilliUnits ?: 0L
                                val productOutOfStock = isOutOfStock(p.stockMilliUnits)
                                val productLowStock = !productOutOfStock && isBelowReorderPoint(
                                    soldLast90Days, p.stockMilliUnits, p.leadTimeDays, p.safetyStockDays
                                )
                                val productDetails = "SKU: " + p.sku + (if (p.description.isNotBlank()) "\n" + p.description else "") + "\nPrecio: " + money(p.priceCents) + " · Costo: " + money(p.costCents) + "\nStock: " + quantity(p.stockMilliUnits) + (if (productOutOfStock) " · Agotado" else "") + (if (ProductPhotoSharing.hasProductPhoto(context, p.id)) "\nImagen de referencia agregada" else "") + if (p.active) "\nActivo" else "\nArchivado"
                                if (ProductPhotoSharing.hasProductPhoto(context, p.id)) {
                                    Row(
                                        Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        ProductPhotoThumbnail(p.id, productPhotoRevision, Modifier.size(82.dp))
                                        Column(Modifier.weight(1f)) { PanelCard(p.name, productDetails) }
                                    }
                                } else {
                                    PanelCard(p.name, productDetails)
                                }
                                if (productOutOfStock) {
                                    Text("AGOTADO · Reposición necesaria", color = Red, fontSize = 13.sp, fontWeight = FontWeight.Bold)
                                } else if (productLowStock) {
                                    Text("STOCK BAJO · Alcanzó el punto de pedido", color = Gold, fontSize = 13.sp, fontWeight = FontWeight.Bold)
                                }
                                Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                    FlowRow(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                                        verticalArrangement = Arrangement.spacedBy(2.dp)
                                    ) {
                                        TextButton(onClick = { editingProductId = p.id }, colors = ButtonDefaults.textButtonColors(contentColor = Blue)) { Text("Editar", fontWeight = FontWeight.SemiBold, maxLines = 1, softWrap = false, overflow = TextOverflow.Ellipsis) }
                                        TextButton(onClick = {
                                            pendingProductPhotoId = p.id
                                            onExternalPickerStarted()
                                            try {
                                                productPhotoPicker.launch("image/*")
                                            } catch (cancelled: kotlinx.coroutines.CancellationException) { throw cancelled }
catch (error: Exception) {
                                                onExternalPickerFinished()
                                                pendingProductPhotoId = null
                                                failure = error.message ?: "No se pudo abrir el selector de fotografías."
                                            }
                                        }, colors = ButtonDefaults.textButtonColors(contentColor = Blue)) { Text(if (ProductPhotoSharing.hasProductPhoto(context, p.id)) "Cambiar foto" else "Agregar foto", fontWeight = FontWeight.SemiBold, maxLines = 1, softWrap = false, overflow = TextOverflow.Ellipsis) }
                                    }
                                    FlowRow(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                                        verticalArrangement = Arrangement.spacedBy(2.dp)
                                    ) {
                                        TextButton(
                                            enabled = ProductPhotoSharing.hasProductPhoto(context, p.id),
                                            onClick = {
                                                try {
                                                    ProductPhotoSharing.shareToWhatsAppStatus(context, p.id, p.name)
                                                    failure = null
                                                } catch (cancelled: kotlinx.coroutines.CancellationException) { throw cancelled }
catch (error: Exception) {
                                                    failure = error.message ?: "No se pudo compartir la fotografía."
                                                }
                                            }, colors = ButtonDefaults.textButtonColors(contentColor = Blue, disabledContentColor = Muted)) { Text("Publicar en estado de WhatsApp", fontWeight = FontWeight.SemiBold, maxLines = 2, softWrap = true, overflow = TextOverflow.Ellipsis) }
                                        TextButton(
                                            colors = ButtonDefaults.textButtonColors(contentColor = if (p.active) Red else Color(0xFF35D4A0)),onClick = {
                                            transferScope.launch {
                                                try {
                                                    withContext(Dispatchers.IO) { database.gestionProDao().setProductActive(p.id, !p.active, LocalDateTime.now().toString()) }
                                                    message = if (p.active) "Producto archivado; se conserva su historial." else "Producto reactivado."
                                                    refresh++
                                                } catch (cancelled: kotlinx.coroutines.CancellationException) { throw cancelled }
catch (error: Exception) { failure = error.message ?: "No se pudo actualizar el producto." }
                                            }
                                        }) { Text(if (p.active) "Archivar" else "Reactivar", maxLines = 1, softWrap = false, overflow = TextOverflow.Ellipsis) }
                                    }
                                }
                            }
                        }
                    }
                    Section.SUPPLIERS -> {
                        val normalizedSupplierFilter = supplierFilter.trim().lowercase(Locale.ROOT)
                        val visibleSuppliers = suppliers.filter { supplier ->
                            val matchesStatus = when (supplierStatusFilter) {
                                "ARCHIVED" -> !supplier.active
                                "ALL" -> true
                                else -> supplier.active
                            }
                            matchesStatus && (
                                normalizedSupplierFilter.isBlank() ||
                                    supplier.name.lowercase(Locale.ROOT).contains(normalizedSupplierFilter) ||
                                    supplier.document.orEmpty().lowercase(Locale.ROOT).contains(normalizedSupplierFilter) ||
                                    supplier.phone.lowercase(Locale.ROOT).contains(normalizedSupplierFilter)
                            )
                        }
                        item { ReportSectionHeader("Directorio de proveedores") }
                        item {
                            Card(
                                modifier = Modifier.fillMaxWidth(),
                                shape = RoundedCornerShape(16.dp),
                                colors = CardDefaults.cardColors(containerColor = Color(0xFF0D203D)),
                                border = androidx.compose.foundation.BorderStroke(1.dp, Color(0xFF45D6A4).copy(alpha = 0.42f))
                            ) {
                                Row(
                                    modifier = Modifier.fillMaxWidth().background(Brush.linearGradient(listOf(Color(0xFF173A5A), Color(0xFF142344), Color(0xFF261C46)))).padding(horizontal = 14.dp, vertical = 10.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.SpaceBetween
                                ) {
                                    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                        Text("Proveedores", color = Color.White, fontWeight = FontWeight.Bold)
                                        Text("Registra un proveedor cuando lo necesites.", color = Muted, fontSize = 12.sp)
                                    }
                                    TextButton(onClick = { supplierEditorExpanded = !supplierEditorExpanded }) {
                                        Text(if (supplierEditorExpanded) "Cerrar" else "＋ Nuevo", color = Color(0xFF45D6A4), fontWeight = FontWeight.Bold)
                                    }
                                }
                            }
                        }
                        if (supplierEditorExpanded) item {
                            SupplierEditor { name, document, phone, address, openingBalance, openingBalanceDate ->
                                withContext(Dispatchers.IO) {
                                    val openingCents = if (openingBalance.isBlank()) 0L else cents(openingBalance)
                                    val openingDate = validateOpeningBalanceDate(openingCents, openingBalanceDate)
                                    database.gestionProDao().createSupplierWithOpeningBalance(SupplierEntity(
                                        id = UUID.randomUUID().toString(), name = name.trim(),
                                        document = document.trim().ifBlank { null }, phone = phone.trim(),
                                        address = address.trim(), createdAt = LocalDateTime.now().toString(),
                                        openingBalanceCents = openingCents, openingBalanceAt = openingDate
                                    ))
                                }
                                message = "Proveedor guardado."
                                supplierEditorExpanded = false
                                refresh++
                            }
                        }
                        item {
                            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                Metric("Total", suppliers.size.toString(), Modifier.weight(1f), Color(0xFF45D6A4), compact = true)
                                Metric("Activos", suppliers.count { it.active }.toString(), Modifier.weight(1f), Color(0xFF35D4A0), compact = true)
                                Metric("Archivados", suppliers.count { !it.active }.toString(), Modifier.weight(1f), Color(0xFF8A9BB8), compact = true)
                            }
                            OutlinedTextField(
                                value = supplierFilter,
                                onValueChange = { supplierFilter = it },
                                label = { Text("Buscar proveedor") },
                                placeholder = { Text("Nombre, documento o teléfono") },
                                singleLine = true,
                                trailingIcon = {
                                    if (supplierFilter.isNotBlank()) {
                                        IconButton(onClick = { supplierFilter = "" }) {
                                            Icon(Icons.Filled.Close, contentDescription = "Limpiar búsqueda", tint = Muted)
                                        }
                                    }
                                },
                                modifier = Modifier.fillMaxWidth(),
                                shape = RoundedCornerShape(14.dp),
                                colors = androidx.compose.material3.TextFieldDefaults.colors(
                                    focusedTextColor = Color.White,
                                    unfocusedTextColor = Color.White,
                                    focusedLabelColor = Color(0xFF08DFFF),
                                    unfocusedLabelColor = Muted,
                                    focusedIndicatorColor = Color(0xFF08DFFF),
                                    unfocusedIndicatorColor = Muted.copy(alpha = 0.55f),
                                    cursorColor = Color(0xFF08DFFF),
                                    focusedContainerColor = Navy.copy(alpha = 0.30f),
                                    unfocusedContainerColor = Navy.copy(alpha = 0.18f)
                                )
                            )
                        }
                        item {
                            FlowRow(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                verticalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                FilterChip(selected = supplierStatusFilter == "ACTIVE", onClick = { supplierStatusFilter = "ACTIVE" }, label = { Text("Activos (${suppliers.count { it.active }})") }, shape = RoundedCornerShape(12.dp), colors = FilterChipDefaults.filterChipColors(selectedContainerColor = Color(0xFF123B50), selectedLabelColor = Color.White, labelColor = Muted))
                                FilterChip(selected = supplierStatusFilter == "ARCHIVED", onClick = { supplierStatusFilter = "ARCHIVED" }, label = { Text("Archivados (${suppliers.count { !it.active }})") }, shape = RoundedCornerShape(12.dp), colors = FilterChipDefaults.filterChipColors(selectedContainerColor = Color(0xFF123B50), selectedLabelColor = Color.White, labelColor = Muted))
                                FilterChip(selected = supplierStatusFilter == "ALL", onClick = { supplierStatusFilter = "ALL" }, label = { Text("Todos (${suppliers.size})") }, shape = RoundedCornerShape(12.dp), colors = FilterChipDefaults.filterChipColors(selectedContainerColor = Color(0xFF123B50), selectedLabelColor = Color.White, labelColor = Muted))
                            }
                        }
                        item { Text("Mostrando ${visibleSuppliers.size} de ${suppliers.size} proveedores", color = Color.White, fontWeight = FontWeight.Bold) }
                        if (suppliers.isEmpty()) item { PanelCard("Sin proveedores", "Registra tus suplidores para controlar compras y pagos.") }
                        else if (visibleSuppliers.isEmpty()) item { PanelCard("Sin resultados", "No hay proveedores que coincidan con la búsqueda.") }
                        items(visibleSuppliers, key = { it.id }) { supplier ->
                            Column(verticalArrangement = Arrangement.spacedBy(5.dp)) {
                                PanelCard(supplier.name, "Documento: " + (supplier.document ?: "No indicado") + "\nTeléfono: " + supplier.phone + "\nDirección: " + supplier.address + if (supplier.active) "\nActivo" else "\nArchivado")
                                FlowRow(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                                    verticalArrangement = Arrangement.spacedBy(2.dp)
                                ) {
                                    TextButton(onClick = { editingSupplierId = supplier.id }, colors = ButtonDefaults.textButtonColors(contentColor = Blue)) { Text("Editar", fontWeight = FontWeight.SemiBold, maxLines = 1, softWrap = false, overflow = TextOverflow.Ellipsis) }
                                    TextButton(onClick = {
                                        expandedSupplierStatementId = if (expandedSupplierStatementId == supplier.id) null else supplier.id
                                    }, colors = ButtonDefaults.textButtonColors(contentColor = Blue)) { Text(if (expandedSupplierStatementId == supplier.id) "Ocultar estado" else "Estado de cuenta", fontWeight = FontWeight.SemiBold, maxLines = 1, softWrap = false, overflow = TextOverflow.Ellipsis) }
                                    TextButton(
                                        colors = ButtonDefaults.textButtonColors(contentColor = if (supplier.active) Red else Color(0xFF35D4A0)),
                                        onClick = {
                                            transferScope.launch {
                                                try {
                                                    withContext(Dispatchers.IO) { database.gestionProDao().setSupplierActive(supplier.id, !supplier.active) }
                                                    message = if (supplier.active) "Proveedor archivado; su historial se conserva." else "Proveedor reactivado."
                                                    refresh++
                                                } catch (cancelled: kotlinx.coroutines.CancellationException) { throw cancelled }
                                                catch (error: Exception) { failure = error.message ?: "No se pudo actualizar el proveedor." }
                                            }
                                        }
                                    ) { Text(if (supplier.active) "Archivar" else "Reactivar", maxLines = 1, softWrap = false, overflow = TextOverflow.Ellipsis) }
                                }
                                if (expandedSupplierStatementId == supplier.id) {
                                    AccountStatementPanel(title = supplier.name, supplierId = supplier.id, dao = database.gestionProDao(), refreshKey = refresh, onChanged = { refresh++ })
                                }
                            }
                        }
                    }
                    Section.SALES -> {
                        item { ReportSectionHeader("Registrar y consultar ventas") }
                        item {
                            MultiItemTransactionEditor("Registrar venta", customers.filter { it.active }.map { it.id to it.name }, products.filter { it.active }, true, database.gestionProDao(), businessName = businessProfile.businessName, servicesEnabled = moduleFeatureSettings?.servicesEnabled == true, agendaEnabled = moduleFeatureSettings?.agendaEnabled == true, defaultSaleEntryMode = businessProfile.defaultSaleEntryMode, bankAccountsRefreshKey = refresh) { operationId, partyId, cart, discount, delivery, initialPayment, due, paymentMethod, bankAccountId, transactionCurrencyCode, exchangeRateText, originalAmountMinorUnits, initialPaymentCurrencyCode, initialPaymentOriginalAmountMinorUnits, initialPaymentRateText ->
                                val id = operationId
                                val subtotal = cart.fold(0L) { sum, item -> Math.addExact(sum, item.lineTotalCents) }
                                val discountCents = cents(discount)
                                val deliveryCents = cents(delivery)
                                require(discountCents <= subtotal) { "El descuento supera el subtotal." }
                                require(deliveryCents >= 0L) { "El cargo de delivery no puede ser negativo." }
                                val total = Math.addExact(subtotal - discountCents, deliveryCents)
                                val now = LocalDateTime.now().toString()
                                val sale = SaleEntity(id, partyId, subtotal, discountCents, total, 0L, total, "open", now, due, deliveryCents)
                                val lines = cart.mapNotNull { item ->
                                    item.product?.let { product ->
                                        SaleLineEntity(
                                            UUID.randomUUID().toString(), id, product.id, item.description,
                                            item.quantityMilliUnits, item.unitPriceCents, item.lineTotalCents,
                                            product.costCents, product.costCents > 0L
                                        )
                                    }
                                }
                                val serviceLines = cart.filter { it.serviceId != null }.map { item ->
                                    SaleServiceLineEntity(
                                        id = UUID.randomUUID().toString(), saleId = id,
                                        serviceId = item.serviceId, description = item.description,
                                        quantityMilliUnits = item.quantityMilliUnits,
                                        unitPriceCents = item.unitPriceCents,
                                        lineTotalCents = item.lineTotalCents,
                                        unitCostCents = item.unitCostCents,
                                        appointmentId = item.appointmentId
                                    )
                                }
                                withContext(Dispatchers.IO) {
                                    database.gestionProDao().createSaleWithInitialPaymentIdempotent(
                                        idempotencyKey = operationId,
                                        sale = sale,
                                        lines = lines,
                                        initialPaymentCents = cents(initialPayment),
                                        paidAt = now,
                                        paymentMethod = paymentMethod,
                                        serviceLines = serviceLines,
                                        bankAccountId = bankAccountId,
                                        currencyCode = businessProfile.currencyCode
                                    )
                                }
                                message = "Venta registrada; productos descontados y servicios incluidos."
                                salesPageIndex = 0
                                refresh++
                            }
                        }
                        item {
                            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                                Text("Historial de ventas · $salesTotal registros", color = Color.White, fontWeight = FontWeight.Bold, maxLines = 2, softWrap = true, overflow = TextOverflow.Ellipsis)
                                TextButton(onClick = { salesHistoryExpanded = !salesHistoryExpanded }) {
                                    Text(if (salesHistoryExpanded) "Ocultar" else "Mostrar", color = Blue)
                                }
                            }
                        }
                        item {
                            if (salesHistoryExpanded) HistoryPaginationBar(pageIndex = salesPageIndex, total = salesTotal, onPrevious = { salesPageIndex-- }, onNext = { salesPageIndex++ })
                        }
                        items(if (salesHistoryExpanded) sales else emptyList(), key = { it.id }) { sale ->
                            Column(verticalArrangement = Arrangement.spacedBy(5.dp)) {
                                val saleCustomer = customers.firstOrNull { it.id == sale.customerId }
                                PanelCard("Venta " + sale.id.take(8) + " · " + (saleCustomer?.name ?: "Venta directa"), "Total " + money(sale.totalCents) + " · Saldo " + money(sale.balanceCents) + " · " + sale.status)
                                SaleReturnHistoryInline(sale.id, database.gestionProDao())
                                TextButton(
                                    onClick = {
                                        transferScope.launch {
                                            try {
                                                val dao = database.gestionProDao()
                                                val (lines, serviceLines) = withContext(Dispatchers.IO) {
                                                    dao.saleLinesForSale(sale.id) to dao.saleServiceLinesForSale(sale.id)
                                                }
                                                val detail = buildList {
                                                    addAll(lines.map { line ->
                                                        "• Producto · ${line.description}: ${quantity(line.quantityMilliUnits)} × ${money(line.unitPriceCents)} = ${money(line.lineTotalCents)}"
                                                    })
                                                    addAll(serviceLines.map { line ->
                                                        "• Servicio · ${line.description}: ${quantity(line.quantityMilliUnits)} × ${money(line.unitPriceCents)} = ${money(line.lineTotalCents)}"
                                                    })
                                                }.joinToString("\n")
                                                val invoice = saleInvoiceMessage(
                                                    businessName = businessProfile.businessName,
                                                    ownerName = businessProfile.ownerName,
                                                    businessPhone = businessProfile.phone,
                                                    address = businessProfile.address,
                                                    taxId = businessProfile.taxId,
                                                    email = businessProfile.email,
                                                    businessWhatsapp = businessProfile.whatsapp,
                                                    customerName = saleCustomer?.name ?: "Cliente",
                                                    saleReference = sale.id,
                                                    saleDate = sale.createdAt,
                                                    detail = detail,
                                                    subtotalCents = sale.subtotalCents,
                                                    discountCents = sale.discountCents,
                                                    deliveryCents = sale.deliveryCents,
                                                    totalCents = sale.totalCents,
                                                    paidCents = sale.paidCents,
                                                    balanceCents = sale.balanceCents,
                                                    dueDate = sale.dueAt,
                                                    money = ::money
                                                )
                                                val phone = saleCustomer?.phone.orEmpty()
                                                // For occasional sales, an empty phone opens Android's
                                                // share sheet so WhatsApp can be selected manually.
                                                openWhatsAppMessage(context, phone, invoice)
                                                failure = null
                                            } catch (cancelled: kotlinx.coroutines.CancellationException) { throw cancelled }
catch (error: Exception) { failure = error.message ?: "No se pudo preparar la factura para WhatsApp." }
                                        }
                                    },
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    Text("Enviar factura por WhatsApp", maxLines = 2, softWrap = true, overflow = TextOverflow.Ellipsis)
                                }
                                if (sale.status != "cancelled") {
                                    TextButton(onClick = { saleCancelTarget = sale }, modifier = Modifier.fillMaxWidth(), enabled = sale.paidCents == 0L, colors = ButtonDefaults.textButtonColors(contentColor = Red, disabledContentColor = Muted)) { Text("Anular venta sin pagos", maxLines = 2, softWrap = true, overflow = TextOverflow.Ellipsis) }
                                }
                            }
                        }

                    }
                    Section.PURCHASES -> {
                        item {
                            Card(
                                modifier = Modifier.fillMaxWidth(),
                                shape = RoundedCornerShape(20.dp),
                                colors = CardDefaults.cardColors(containerColor = Color.Transparent),
                                border = androidx.compose.foundation.BorderStroke(1.dp, Color(0xFFB18CFF).copy(alpha = 0.38f))
                            ) {
                                Row(
                                    modifier = Modifier.fillMaxWidth()
                                        .background(androidx.compose.ui.graphics.Brush.linearGradient(
                                            listOf(Color(0xFF172B50), Color(0xFF29204B), Color(0xFF102A3D))
                                        ))
                                        .padding(horizontal = 16.dp, vertical = 15.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(13.dp)
                                ) {
                                    Box(
                                        modifier = Modifier.size(46.dp)
                                            .background(Color(0xFFB18CFF).copy(alpha = 0.18f), RoundedCornerShape(14.dp)),
                                        contentAlignment = Alignment.Center
                                    ) {
                                        Icon(Icons.Filled.ShoppingBag, contentDescription = null, tint = Color(0xFFD2B8FF), modifier = Modifier.size(25.dp))
                                    }
                                    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                                        Text("Compras y abastecimiento", color = Color.White, fontWeight = FontWeight.Bold, fontSize = 17.sp)
                                        Text("Registra entradas, consulta el historial y conserva el control de tus proveedores.", color = Color(0xFFC2CDE0), fontSize = 12.sp, lineHeight = 17.sp)
                                    }
                                }
                            }
                        }
                        item {
                            MultiItemTransactionEditor("Registrar compra", suppliers.filter { it.active }.map { it.id to it.name }, products.filter { it.active }, false, database.gestionProDao(), defaultPurchaseEntryMode = businessProfile.defaultPurchaseEntryMode, bankAccountsRefreshKey = refresh) { operationId, partyId, cart, discount, delivery, initialPayment, due, paymentMethod, bankAccountId, transactionCurrencyCode, exchangeRateText, originalAmountMinorUnits, initialPaymentCurrencyCode, initialPaymentOriginalAmountMinorUnits, initialPaymentRateText ->
                                val id = operationId
                                val subtotal = cart.fold(0L) { sum, item -> Math.addExact(sum, item.lineTotalCents) }
                                val discountCents = cents(discount)
                                require(discountCents <= subtotal) { "El descuento supera el subtotal." }
                                val now = LocalDateTime.now().toString()
                                val purchase = PurchaseEntity(id, partyId, subtotal, discountCents, subtotal - discountCents, 0L, subtotal - discountCents, "open", now, due)
                                val lines = cart.map { item ->
                                    val product = item.product ?: throw IllegalArgumentException("Las compras solo admiten productos.")
                                    PurchaseLineEntity(UUID.randomUUID().toString(), id, product.id, item.description, item.quantityMilliUnits, item.unitPriceCents, item.lineTotalCents)
                                }
                                val purchaseRate = if (transactionCurrencyCode != businessProfile.currencyCode) {
                                    ExchangeRateEntity(
                                        id = UUID.randomUUID().toString(),
                                        sourceCurrency = transactionCurrencyCode,
                                        targetCurrency = businessProfile.currencyCode,
                                        rate = exchangeRateText ?: throw IllegalArgumentException("Falta la tasa de cambio."),
                                        effectiveAt = LocalDate.now().toString(),
                                        source = "Tasa indicada al registrar la compra",
                                        createdAt = now
                                    )
                                } else null
                                val initialPaymentRate = if (initialPaymentCurrencyCode != businessProfile.currencyCode && cents(initialPayment) > 0L) {
                                    ExchangeRateEntity(
                                        id = "purchase-initial-payment-rate:$id",
                                        sourceCurrency = initialPaymentCurrencyCode,
                                        targetCurrency = businessProfile.currencyCode,
                                        rate = initialPaymentRateText ?: throw IllegalArgumentException("Falta la tasa del abono inicial."),
                                        effectiveAt = LocalDate.now().toString(),
                                        source = "Tasa indicada al registrar el abono inicial",
                                        createdAt = now
                                    )
                                } else null
                                withContext(Dispatchers.IO) {
                                    database.gestionProDao().createPurchaseWithInitialPayment(
                                        purchase, lines, cents(initialPayment), now, paymentMethod, bankAccountId,
                                        transactionCurrencyCode, purchaseRate, originalAmountMinorUnits,
                                        businessProfile.currencyCode,
                                        initialPaymentCurrencyCode.takeIf { cents(initialPayment) > 0L },
                                        initialPaymentOriginalAmountMinorUnits.takeIf { cents(initialPayment) > 0L },
                                        initialPaymentRate
                                    )
                                }
                                message = "Compra registrada; inventario incrementado."
                                purchasesPageIndex = 0
                                refresh++
                            }
                        }
                        item {
                            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                                Text("Historial de compras · $purchasesTotal registros", color = Color.White, fontWeight = FontWeight.Bold, maxLines = 2, softWrap = true, overflow = TextOverflow.Ellipsis)
                                TextButton(onClick = { purchasesHistoryExpanded = !purchasesHistoryExpanded }) {
                                    Text(if (purchasesHistoryExpanded) "Ocultar" else "Mostrar", color = Blue)
                                }
                            }
                        }
                        item {
                            if (purchasesHistoryExpanded) HistoryPaginationBar(pageIndex = purchasesPageIndex, total = purchasesTotal, onPrevious = { purchasesPageIndex-- }, onNext = { purchasesPageIndex++ })
                        }
                        items(if (purchasesHistoryExpanded) purchases else emptyList(), key = { it.id }) { purchase ->
                            Column(verticalArrangement = Arrangement.spacedBy(5.dp)) {
                                PanelCard("Compra " + purchase.id.take(8) + " · " + (suppliers.firstOrNull { it.id == purchase.supplierId }?.name ?: "Sin proveedor"), "Total " + money(purchase.totalCents) + " · Saldo " + money(purchase.balanceCents) + " · " + purchase.status)
                                PurchaseLineHistoryInline(purchase.id, database.gestionProDao())
                                PurchaseReturnHistoryInline(purchase.id, database.gestionProDao())
                                if (purchase.status != "cancelled") {
                                    TextButton(onClick = { purchaseCancelTarget = purchase }, enabled = purchase.paidCents == 0L, colors = ButtonDefaults.textButtonColors(contentColor = Red, disabledContentColor = Muted)) { Text("Anular compra sin pagos", maxLines = 2, softWrap = true, overflow = TextOverflow.Ellipsis) }
                                }
                            }
                        }

                    }
                    Section.RETURNS -> {
                        item { ReportSectionHeader("Devoluciones de ventas") }
                        item {
                            SaleReturnEditor(
                                sales = sales.filter { it.status != "cancelled" },
                                bankAccounts = bankAccounts,
                                loadLines = { saleId ->
                                    withContext(Dispatchers.IO) {
                                        val dao = database.gestionProDao()
                                        dao.saleLinesForSale(saleId).map { line ->
                                            SaleReturnOption(
                                                line,
                                                dao.returnedQuantityForSaleLine(line.id),
                                                dao.returnedAmountForSaleLine(line.id),
                                                dao.saleLineNetAmountCents(saleId, line.id)
                                            )
                                        }
                                    }
                                },
                                loadReturns = { saleId ->
                                    withContext(Dispatchers.IO) {
                                        database.gestionProDao().saleReturnsForSale(saleId)
                                    }
                                },
                                completeRefund = { returnId, method, bankAccountId ->
                                    withContext(Dispatchers.IO) {
                                        database.gestionProDao().completeSaleRefund(returnId, LocalDateTime.now().toString(), method, bankAccountId)
                                    }
                                    message = "Reembolso de venta confirmado."
                                    refresh++
                                },
                                save = { operationId, createdAt, sale, drafts, reason, settlement, paymentMethod ->
                                    val id = operationId
                                    val total = drafts.fold(0L) { sum, draft -> Math.addExact(sum, draft.amountCents) }
                                    val ret = SaleReturnEntity(id, sale.id, total, settlement, reason, createdAt, paymentMethod)
                                    val returnLines = drafts.map { draft ->
                                        SaleReturnLineEntity(
                                            UUID.nameUUIDFromBytes("$id:${draft.line.id}".toByteArray(Charsets.UTF_8)).toString(), id, draft.line.id, draft.line.productId,
                                            draft.quantityMilliUnits, draft.amountCents,
                                            com.gestiopro.app.domain.calculateLineTotalCents(draft.quantityMilliUnits, draft.line.unitCostCents),
                                            draft.condition
                                        )
                                    }
                                    withContext(Dispatchers.IO) { database.gestionProDao().createSaleReturn(ret, returnLines) }
                                    message = "Devolución registrada: ${drafts.size} artículo(s); saldos e inventario actualizados."
                                    refresh++
                                }
                            )
                        }
                    }
                    Section.PURCHASE_RETURNS -> {
                        item { ReportSectionHeader("Devoluciones a proveedores") }
                        item {
                            PurchaseReturnEditor(
                                purchases = purchases.filter { it.status != "cancelled" },
                                bankAccounts = bankAccounts,
                                loadLines = { purchaseId ->
                                    withContext(Dispatchers.IO) {
                                        val dao = database.gestionProDao()
                                        dao.purchaseLinesForPurchase(purchaseId).map { line ->
                                            PurchaseReturnOption(
                                                line,
                                                dao.returnedQuantityForPurchaseLine(line.id),
                                                dao.returnedAmountForPurchaseLine(line.id),
                                                dao.purchaseLineNetAmountCents(purchaseId, line.id),
                                                dao.findProduct(line.productId)?.stockMilliUnits ?: 0L
                                            )
                                        }
                                    }
                                },
                                loadReturns = { purchaseId ->
                                    withContext(Dispatchers.IO) {
                                        database.gestionProDao().purchaseReturnsForPurchase(purchaseId)
                                    }
                                },
                                completeRefund = { returnId, method, bankAccountId ->
                                    withContext(Dispatchers.IO) {
                                        database.gestionProDao().completePurchaseRefund(returnId, LocalDateTime.now().toString(), method, bankAccountId)
                                    }
                                    message = "Reembolso del proveedor confirmado."
                                    refresh++
                                },
                                save = { operationId, createdAt, purchase, drafts, reason, settlement, paymentMethod ->
                                    val id = operationId
                                    val total = drafts.fold(0L) { sum, draft -> Math.addExact(sum, draft.amountCents) }
                                    val header = PurchaseReturnEntity(id, purchase.id, total, settlement, reason, createdAt, paymentMethod)
                                    val returnLines = drafts.map { draft ->
                                        PurchaseReturnLineEntity(
                                            UUID.nameUUIDFromBytes("$id:${draft.line.id}".toByteArray(Charsets.UTF_8)).toString(), id, draft.line.id,
                                            draft.line.productId, draft.quantityMilliUnits, draft.amountCents
                                        )
                                    }
                                    withContext(Dispatchers.IO) {
                                        database.gestionProDao().createPurchaseReturn(header, returnLines)
                                    }
                                    message = "Devolución al proveedor registrada: ${drafts.size} artículo(s); inventario y saldo actualizados."
                                    refresh++
                                }
                            )
                        }
                    }
                    Section.PRODUCTION -> {
                        if (businessProfile.productionModuleEnabled) {
                            item { ReportSectionHeader("Registrar producción") }
                            item {
                                ProductionModuleEditor(products = products) { batch, ingredients, newProduct ->
                                    withContext(Dispatchers.IO) {
                                        database.gestionProDao().registerProductionBatch(batch, ingredients, newProduct)
                                    }
                                    message = "Producción registrada. El inventario y el costo promedio se actualizaron correctamente."
                                    failure = null
                                    productionPageIndex = 0
                                    refresh++
                                }
                            }
                            item {
                                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                                    Text("Historial de producción · $productionTotal lotes", color = Color.White, fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f))
                                    TextButton(onClick = { productionHistoryExpanded = !productionHistoryExpanded }) { Text(if (productionHistoryExpanded) "Ocultar" else "Mostrar", color = Blue) }
                                }
                            }
                            if (productionHistoryExpanded) item {
                                HistoryPaginationBar(pageIndex = productionPageIndex, total = productionTotal, onPrevious = { productionPageIndex-- }, onNext = { productionPageIndex++ })
                            }
                            if (productionHistoryExpanded) item {
                                if (productionBatches.isEmpty()) {
                                    PanelCard("Todavía no hay lotes", "Cuando registres una fabricación, aparecerá aquí con su costo y fecha.")
                                } else {
                                    Column(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalAlignment = Alignment.CenterHorizontally,
                                        verticalArrangement = Arrangement.spacedBy(8.dp)
                                    ) {
                                        productionBatches.forEach { batch ->
                                            val productName = products.firstOrNull { it.id == batch.productId }?.name ?: "Producto"
                                            Card(
                                                modifier = Modifier.fillMaxWidth().widthIn(max = 760.dp),
                                                colors = CardDefaults.cardColors(containerColor = Color.Transparent),
                                                shape = RoundedCornerShape(14.dp),
                                                border = androidx.compose.foundation.BorderStroke(1.dp, Color(0xFFFFA86B).copy(alpha = 0.62f)),
                                                elevation = CardDefaults.cardElevation(defaultElevation = 6.dp)
                                            ) {
                                                Column(Modifier.fillMaxWidth().background(
                                                    androidx.compose.ui.graphics.Brush.linearGradient(listOf(Color(0xFF102B4C), Color(0xFF17183D), Color(0xFF0A1730)))
                                                ).padding(14.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                                    Text(productName, color = Color.White, fontWeight = FontWeight.Bold, maxLines = 2, overflow = TextOverflow.Ellipsis)
                                                    Text("Cantidad: ${quantity(batch.quantityMilliUnits)} · Costo unitario: ${money(batch.unitCostCents)}", color = Muted, fontSize = 14.sp, maxLines = 2, overflow = TextOverflow.Ellipsis)
                                                    Text("Costo total: ${money(batch.totalCostCents)} · ${if (batch.mode == "recipe") "Por receta" else "Producción rápida"}", color = Muted, fontSize = 14.sp, maxLines = 2, overflow = TextOverflow.Ellipsis)
                                                    Text(batch.createdAt.replace("T", " ").take(16), color = Muted, fontSize = 12.sp)
                                                    if (batch.notes.isNotBlank()) Text(batch.notes, color = Color.White, fontSize = 13.sp, lineHeight = 19.sp, maxLines = 3, overflow = TextOverflow.Ellipsis)
                                                    TextButton(
                                                        onClick = {
                                                            if (expandedProductionBatchId == batch.id) {
                                                                expandedProductionBatchId = null
                                                            } else {
                                                                expandedProductionBatchId = batch.id
                                                                if (!productionConsumptionDetails.containsKey(batch.id)) {
                                                                    transferScope.launch {
                                                                        try {
                                                                            val details = withContext(Dispatchers.IO) {
                                                                                database.gestionProDao().productionConsumptionsForBatch(batch.id)
                                                                            }
                                                                            productionConsumptionDetails = productionConsumptionDetails + (batch.id to details)
                                                                        } catch (cancelled: kotlinx.coroutines.CancellationException) { throw cancelled }
catch (error: Exception) {
                                                                            failure = error.message ?: "No se pudo cargar el detalle del lote."
                                                                        }
                                                                    }
                                                                }
                                                            }
                                                        }
                                                    ) { Text(if (expandedProductionBatchId == batch.id) "Ocultar detalle" else "Ver ingredientes y costos") }
                                                    if (expandedProductionBatchId == batch.id) {
                                                        val details = productionConsumptionDetails[batch.id]
                                                        if (details == null) {
                                                            Text("Cargando detalle...", color = Muted, fontSize = 12.sp)
                                                        } else if (details.isEmpty()) {
                                                            Text("Producción rápida: no se registraron ingredientes por separado. El costo total fue introducido manualmente.", color = Muted, fontSize = 12.sp)
                                                        } else {
                                                            Text("Ingredientes consumidos", color = Color.White, fontWeight = FontWeight.SemiBold, fontSize = 12.sp)
                                                            details.forEach { line ->
                                                                val ingredientName = products.firstOrNull { it.id == line.productId }?.name ?: "Ingrediente archivado"
                                                                Text(
                                                                    "${ingredientName} · ${quantity(line.quantityMilliUnits)} × ${money(line.unitCostCents)} = ${money(line.totalCostCents)}",
                                                                    color = Muted,
                                                                    fontSize = 12.sp,
                                                                    maxLines = 2,
                                                                    overflow = TextOverflow.Ellipsis
                                                                )
                                                            }
                                                            if (batch.additionalCostCents > 0L) {
                                                                Text("Costos adicionales: ${money(batch.additionalCostCents)}", color = Muted, fontSize = 12.sp)
                                                            }
                                                        }
                                                    }
                                                }
                                            }
                                        }
                                    }
                                }
                            }
                        } else {
                            item {
                                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                                    PanelCard(
                                        "Módulo desactivado",
                                        "La captura de nuevos lotes está desactivada. El historial y los costos registrados se conservan."
                                    )
                                    ReportSectionHeader("Historial de producción conservado · $productionTotal lotes")
                                    Row(
                                        Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.SpaceBetween,
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Text("Página ${productionPageIndex + 1} de ${maxOf(1, (productionTotal + HISTORY_PAGE_SIZE - 1) / HISTORY_PAGE_SIZE)}", color = Muted)
                                        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                            TextButton(onClick = { productionPageIndex-- }, enabled = productionPageIndex > 0, colors = ButtonDefaults.textButtonColors(contentColor = Blue, disabledContentColor = Muted)) { Text("Anterior") }
                                            TextButton(onClick = { productionPageIndex++ }, enabled = (productionPageIndex + 1) * HISTORY_PAGE_SIZE < productionTotal, colors = ButtonDefaults.textButtonColors(contentColor = Blue, disabledContentColor = Muted)) { Text("Siguiente") }
                                        }
                                    }
                                    if (productionBatches.isEmpty()) {
                                        PanelCard("Todavía no hay lotes", "Los lotes que registres cuando actives el módulo aparecerán aquí.")
                                    } else {
                                        Column(
                                            modifier = Modifier.fillMaxWidth(),
                                            horizontalAlignment = Alignment.CenterHorizontally,
                                            verticalArrangement = Arrangement.spacedBy(8.dp)
                                        ) {
                                        productionBatches.forEach { batch ->
                                            val productName = products.firstOrNull { it.id == batch.productId }?.name ?: "Producto archivado"
                                            Card(
                                                modifier = Modifier.fillMaxWidth().widthIn(max = 760.dp),
                                                colors = CardDefaults.cardColors(containerColor = Color.Transparent),
                                                shape = RoundedCornerShape(14.dp),
                                                border = androidx.compose.foundation.BorderStroke(1.dp, Color(0xFFFFA86B).copy(alpha = 0.62f)),
                                                elevation = CardDefaults.cardElevation(defaultElevation = 6.dp)
                                            ) {
                                                Column(Modifier.fillMaxWidth().background(
                                                    androidx.compose.ui.graphics.Brush.linearGradient(listOf(Color(0xFF102B4C), Color(0xFF17183D), Color(0xFF0A1730)))
                                                ).padding(14.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                                    Text(productName, color = Color.White, fontWeight = FontWeight.Bold, maxLines = 2, overflow = TextOverflow.Ellipsis)
                                                    Text(
                                                        "Cantidad: ${quantity(batch.quantityMilliUnits)} · Costo unitario: ${money(batch.unitCostCents)}",
                                                        color = Muted,
                                                        maxLines = 2,
                                                        overflow = TextOverflow.Ellipsis
                                                    )
                                                    Text(
                                                        "Costo total: ${money(batch.totalCostCents)} · ${if (batch.mode == "recipe") "Por receta" else "Producción rápida"}",
                                                        color = Muted,
                                                        maxLines = 2,
                                                        overflow = TextOverflow.Ellipsis
                                                    )
                                                    Text(batch.createdAt.replace("T", " ").take(16), color = Muted, fontSize = 12.sp)
                                                    if (batch.notes.isNotBlank()) Text(batch.notes, color = Color.White, fontSize = 13.sp, lineHeight = 19.sp, maxLines = 3, overflow = TextOverflow.Ellipsis)
                                                }
                                            }
                                        }
                                        }
                                    }
                                }
                            }
                        }
                    }
                    Section.BUSINESS_PROFILE -> {
                        item { ReportSectionHeader("Centro de Control y personalización") }
                        item {
                            PrimordiaSynSettingsCenter(
                                profile = businessProfile,
                                moduleSettings = moduleFeatureSettings ?: ModuleFeatureSettingsEntity(servicesEnabled = true, agendaEnabled = true, agendaMode = "BOTH", updatedAt = ""),
                                onModuleSettingsChange = { updated ->
                                    transferScope.launch {
                                        try {
                                            withContext(Dispatchers.IO) { database.gestionProDao().saveModuleFeatureSettings(updated) }
                                            moduleFeatureSettings = updated
                                            message = when {
                                                updated.agendaEnabled && updated.agendaMode == "GENERAL" -> "Agenda independiente activada."
                                                updated.agendaEnabled && updated.agendaMode == "SERVICES" -> "Agenda de servicios configurada."
                                                updated.agendaEnabled && updated.agendaMode == "BOTH" -> "Agenda en ambas modalidades."
                                                !updated.agendaEnabled -> "Agenda desactivada. Tus citas y anotaciones se conservan."
                                                !updated.servicesEnabled -> "Servicios desactivados. El historial se conserva."
                                                else -> "Preferencias de módulos guardadas."
                                            }
                                            failure = null
                                        } catch (cancelled: CancellationException) { throw cancelled }
                                        catch (error: Exception) {
                                            failure = error.message ?: "No se pudo guardar la preferencia del módulo."
                                        }
                                    }
                                },
                                onPresetChange = { updated, productionEnabled ->
                                    val previousSettings = moduleFeatureSettings
                                        ?: ModuleFeatureSettingsEntity(servicesEnabled = true, agendaEnabled = true, agendaMode = "BOTH", updatedAt = "")
                                    transferScope.launch {
                                        try {
                                            withContext(Dispatchers.IO) {
                                                database.gestionProDao().saveModuleFeatureSettings(updated)
                                            }
                                            val updatedProfile = businessProfile.copy(productionModuleEnabled = productionEnabled)
                                            updatedProfile.save(context)
                                            moduleFeatureSettings = updated
                                            businessProfile = updatedProfile
                                            message = "Perfil aplicado y guardado correctamente."
                                            failure = null
                                        } catch (cancelled: CancellationException) {
                                            throw cancelled
                                        } catch (error: Exception) {
                                            val rollbackError = runCatching {
                                                withContext(Dispatchers.IO) {
                                                    database.gestionProDao().saveModuleFeatureSettings(previousSettings)
                                                }
                                            }.exceptionOrNull()
                                            failure = if (rollbackError == null) {
                                                error.message ?: "No se pudo aplicar el perfil. Se restauró la configuración anterior."
                                            } else {
                                                "No se pudo aplicar el perfil y tampoco restaurar las preferencias anteriores: " + rollbackError.message
                                            }
                                        }
                                    }
                                },
                                onProfileChange = { updated ->
                                    try {
                                        val productionChanged = updated.productionModuleEnabled != businessProfile.productionModuleEnabled
                                        updated.save(context)
                                        businessProfile = updated
                                        message = if (productionChanged) {
                                            if (updated.productionModuleEnabled) "Producción propia activada." else "Producción propia ocultada. Tus recetas y registros se conservan."
                                        } else {
                                            "Preferencia del Centro de Control guardada correctamente."
                                        }
                                        failure = null
                                        null
                                    } catch (error: Exception) {
                                        message = null
                                        val errorMessage = error.message ?: "No se pudo guardar la preferencia. Inténtalo nuevamente."
                                        failure = errorMessage
                                        errorMessage
                                    }
                                }
                            )
                        }
                        item { ReportSectionHeader("Datos del negocio") }
                        item {
                            BusinessProfileEditor(profile = businessProfile, currencyChangeAllowed = currencyChangeAllowed) { updated ->
                                require(currencyChangeAllowed || updated.currencyCode == businessProfile.currencyCode) { "No se puede cambiar la moneda después de registrar operaciones." }
                                updated.save(context)
                                businessProfile = updated
                                message = "Datos del negocio guardados. Se usarán en facturas y mensajes."
                                failure = null
                            }
                        }
                    }
                    Section.HELP -> {
                        item { HelpCenterScreen(productionEnabled = businessProfile.productionModuleEnabled) }
                    }
                    Section.RECEIVABLES -> {
                        item { ReportSectionHeader("Cuentas por cobrar · CxC") }
                        item {
                            OpeningBalancePaymentEditor(
                                title = "Abonar saldo inicial de cliente",
                                dao = database.gestionProDao(),
                                customerAccount = true,
                                refreshKey = refresh
                             ) { accountId, amount, note, method, operationKey, bankAccountId ->
                                val dao = database.gestionProDao()
                                val result = withContext(Dispatchers.IO) {
                                    try {
                                        dao.registerCustomerOpeningBalancePayment(
                                            accountId, cents(amount), LocalDateTime.now().toString(), note,
                                            externalReference = operationKey, paymentMethod = method,
                                            bankAccountId = bankAccountId
                                        )
                                    } catch (cancelled: kotlinx.coroutines.CancellationException) { throw cancelled }
catch (failure: Exception) {
                                        val alreadyApplied = dao.customerOpeningBalancePaymentHistory(accountId).any {
                                            it.externalReference == operationKey
                                        }
                                        if (alreadyApplied) null else throw failure
                                    }
                                }
                                if (result == null) {
                                    message = "Este abono al saldo inicial ya estaba registrado; el duplicado fue rechazado."
                                } else when (result) {
                                    is com.gestiopro.app.domain.PaymentValidation.Accepted ->
                                        message = "Abono al saldo inicial registrado. Deuda restante: " + money(result.result.remaining.value)
                                    else -> error("No se pudo registrar el abono: importe inválido o superior a la deuda inicial.")
                                }
                                refresh++
                            }
                        }
                        item {
                            PaymentEditor(receivables, customers, bankAccounts) { saleId, amount, note, method, operationKey, bankAccountId ->
                                val result = withContext(Dispatchers.IO) {
                                    val dao = database.gestionProDao()
                                    try {
                                        dao.registerPayment(
                                            saleId, cents(amount), LocalDateTime.now().toString(), note,
                                            externalReference = operationKey, paymentMethod = method,
                                            bankAccountId = bankAccountId
                                        )
                                    } catch (cancelled: kotlinx.coroutines.CancellationException) { throw cancelled }
catch (failure: Exception) {
                                        val alreadyApplied = dao.paymentHistoryForSale(saleId).any {
                                            it.externalReference == operationKey
                                        }
                                        if (alreadyApplied) null else throw failure
                                    }
                                }
                                if (result == null) {
                                    message = "Este abono ya estaba registrado; el reintento duplicado fue rechazado."
                                } else when (result) {
                                    is com.gestiopro.app.domain.PaymentValidation.Accepted -> message = "Abono registrado. Saldo pendiente: " + money(result.result.remaining.value)
                                    else -> error("No se pudo registrar el abono: importe inválido o superior al saldo.")
                                }
                                refresh++
                            }
                        }
                        item { Text("Cuentas pendientes: " + receivables.size, color = Color.White, fontWeight = FontWeight.Bold) }
                        if (receivables.isEmpty()) item { PanelCard("Todo al día", "No hay ventas con saldo pendiente.") }
                        items(receivables, key = { it.id }) { sale ->
                            val customer = customers.firstOrNull { it.id == sale.customerId }
                            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                SaleReceivableHistoryCard(sale, customer?.name ?: "Venta directa", database.gestionProDao(), refresh)
                                TextButton(
                                    enabled = !customer?.phone.isNullOrBlank() && products.any { it.active },
                                    onClick = {
                                        try {
                                            val availableProducts = products.filter { it.active }.take(35)
                                            require(availableProducts.isNotEmpty()) { "Agrega productos activos para compartir el catálogo." }
                                            val catalogReminder = buildString {
                                                append("Hola ${customer?.name ?: "cliente"}, te saludamos de parte de ${businessProfile.businessName.ifBlank { "nuestro negocio" }}.\n\n")
                                                append("Queremos recordarte que tenemos nuestro catálogo actualizado. Aquí puedes ver algunos de nuestros productos disponibles:\n\n")
                                                append("CATÁLOGO DE PRODUCTOS\n")
                                                availableProducts.forEachIndexed { index, product ->
                                                    append("${index + 1}. ${product.name} — ${money(product.priceCents)}\n")
                                                }
                                                val remaining = products.count { it.active } - availableProducts.size
                                                if (remaining > 0) append("\nTenemos ${remaining} producto(s) adicionales.\n")
                                                append("\nSi te interesa algún producto o deseas realizar un pedido, responde a este mensaje y con gusto te atenderemos. ¡Gracias!")
                                            }
                                            require(catalogReminder.length <= 15000) { "El catálogo es demasiado extenso para un solo mensaje." }
                                            openWhatsAppMessage(context, customer?.phone.orEmpty(), catalogReminder)
                                            failure = null
                                        } catch (cancelled: kotlinx.coroutines.CancellationException) { throw cancelled }
catch (error: Exception) { failure = error.message ?: "No se pudo preparar el recordatorio del catálogo." }
                                    }
                                ) { Text("Recordar catálogo por WhatsApp", maxLines = 2, softWrap = true, overflow = TextOverflow.Ellipsis) }
                                TextButton(
                                    enabled = !customer?.phone.isNullOrBlank(),
                                    onClick = {
                                        try {
                                            val collectionMessage = buildString {
                                                append("Hola ${customer?.name ?: "cliente"}, te contactamos de parte de ${businessProfile.businessName.ifBlank { "nuestro negocio" }}.\n\n")
                                                append("Te escribimos para recordarte que tienes un pago pendiente correspondiente a una venta realizada con nosotros. Te solicitamos amablemente realizar el pago del saldo adeudado.\n\n")
                                                append("DETALLE DE TU CUENTA\n")
                                                append("Referencia de venta: ${sale.id.take(8)}\n")
                                                append("Total de la venta: ${money(sale.totalCents)}\n")
                                                append("Abonos recibidos: ${money(sale.paidCents)}\n")
                                                append("MONTO QUE NOS ADEUDAS: ${money(sale.balanceCents)}\n")
                                                if (!sale.dueAt.isNullOrBlank()) append("Fecha de vencimiento: ${sale.dueAt.take(10)}\n")
                                                if (businessProfile.whatsapp.isNotBlank()) append("\nPuedes coordinar el pago o solicitar cualquier aclaración escribiéndonos al ${businessProfile.whatsapp}.\n")
                                                append("\nSi ya realizaste este pago, por favor envíanos el comprobante para actualizar tu cuenta. Gracias por tu atención.")
                                            }
                                            openWhatsAppMessage(context, customer?.phone.orEmpty(), collectionMessage)
                                            failure = null
                                        } catch (cancelled: kotlinx.coroutines.CancellationException) { throw cancelled }
catch (error: Exception) { failure = error.message ?: "No se pudo preparar el mensaje de cobro." }
                                    }
                                ) { Text("Solicitar pago del saldo por WhatsApp", maxLines = 2, softWrap = true, overflow = TextOverflow.Ellipsis) }
                                TextButton(
                                    enabled = !customer?.phone.isNullOrBlank(),
                                    onClick = {
                                        transferScope.launch {
                                            try {
                                                val history = withContext(Dispatchers.IO) { database.gestionProDao().paymentHistoryForSale(sale.id) }
                                                val latestPayment = history.filter { it.amountCents > 0L && !it.externalReference.orEmpty().startsWith("REVERSAL:") }.maxByOrNull { it.paidAt }
                                                require(latestPayment != null) { "Esta venta todavía no tiene abonos registrados." }
                                                val receipt = buildString {
                                                    append("RECIBO DE ABONO · ${businessProfile.businessName.ifBlank { "PrimordiaSyn" }}\n")
                                                    append("Cliente: ${customer?.name ?: "Cliente"}\n")
                                                    append("Venta: ${sale.id.take(8)}\n")
                                                    append("Fecha del abono: ${latestPayment.paidAt.take(10)}\n")
                                                    append("Importe recibido: ${money(latestPayment.amountCents)}\n")
                                                    append("Total de la venta: ${money(sale.totalCents)}\n")
                                                    append("Saldo pendiente registrado: ${money(sale.balanceCents)}\n")
                                                    if (businessProfile.whatsapp.isNotBlank()) append("Contacto del negocio: ${businessProfile.whatsapp}\n")
                                                    append("\nGracias por tu pago.")
                                                }
                                                openWhatsAppMessage(context, customer?.phone.orEmpty(), receipt)
                                                failure = null
                                            } catch (cancelled: kotlinx.coroutines.CancellationException) { throw cancelled }
catch (error: Exception) { failure = error.message ?: "No se pudo preparar el recibo." }
                                        }
                                    }
                                ) { Text("Enviar recibo del último abono", maxLines = 2, softWrap = true, overflow = TextOverflow.Ellipsis) }
                            }
                        }
                    }
                    Section.PAYABLES -> {
                        item { ReportSectionHeader("Cuentas por pagar · CxP") }
                        item {
                            OpeningBalancePaymentEditor(
                                title = "Pagar saldo inicial de proveedor",
                                dao = database.gestionProDao(),
                                customerAccount = false,
                                refreshKey = refresh
                            ) { accountId, amount, note, method, operationKey, bankAccountId ->
                                val dao = database.gestionProDao()
                                val result = withContext(Dispatchers.IO) {
                                    try {
                                        dao.registerSupplierOpeningBalancePayment(
                                            accountId, cents(amount), LocalDateTime.now().toString(), note,
                                            externalReference = operationKey, paymentMethod = method,
                                            bankAccountId = bankAccountId
                                        )
                                    } catch (cancelled: kotlinx.coroutines.CancellationException) { throw cancelled }
catch (failure: Exception) {
                                        val alreadyApplied = dao.supplierOpeningBalancePaymentHistory(accountId).any {
                                            it.externalReference == operationKey
                                        }
                                        if (alreadyApplied) null else throw failure
                                    }
                                }
                                if (result == null) {
                                    message = "Este pago al saldo inicial ya estaba registrado; el duplicado fue rechazado."
                                } else when (result) {
                                    is com.gestiopro.app.domain.PaymentValidation.Accepted ->
                                        message = "Pago del saldo inicial registrado. Deuda restante: " + money(result.result.remaining.value)
                                    else -> error("No se pudo registrar el pago: importe inválido o superior a la deuda inicial.")
                                }
                                refresh++
                            }
                        }
                        item {
                            SupplierPaymentEditor(payables, suppliers, bankAccounts) { purchaseId, baseAmountCents, note, method, operationKey, bankAccountId, paymentCurrencyCode, bankAmountMinorUnits, rateText ->
                                val result = withContext(Dispatchers.IO) {
                                    val dao = database.gestionProDao()
                                    val now = LocalDateTime.now().toString()
                                    val purchaseCurrencyMetadata = dao.transactionCurrency("PURCHASE", purchaseId)
                                    if (purchaseCurrencyMetadata == null) {
                                        require(paymentCurrencyCode == businessProfile.currencyCode &&
                                            bankAmountMinorUnits == baseAmountCents) {
                                            "Las compras históricas sin moneda demostrable solo admiten pagos en la moneda base."
                                        }
                                    }
                                    val paymentRate = if (purchaseCurrencyMetadata == null || paymentCurrencyCode == businessProfile.currencyCode) null else {
                                        val rate = ExchangeRate.fromDecimal(
                                            paymentCurrencyCode, businessProfile.currencyCode,
                                            rateText ?: throw IllegalArgumentException("Indica la tasa aplicada al pago."),
                                            now.take(10), "Tasa indicada al registrar el pago al proveedor"
                                        )
                                        ExchangeRateEntity(
                                            id = "supplier-payment-exchange-rate:$operationKey",
                                            sourceCurrency = rate.sourceCurrency,
                                            targetCurrency = rate.targetCurrency,
                                            rate = rate.rate.toPlainString(),
                                            effectiveAt = rate.effectiveAt,
                                            source = rate.source,
                                            createdAt = now
                                        )
                                    }
                                    try {
                                        dao.registerSupplierPayment(
                                            purchaseId, baseAmountCents, now, note,
                                            externalReference = operationKey, paymentMethod = method,
                                            bankAccountId = bankAccountId,
                                            paymentCurrencyCode = paymentCurrencyCode.takeIf { purchaseCurrencyMetadata != null },
                                            bankMovementAmountMinorUnits = bankAmountMinorUnits.takeIf { purchaseCurrencyMetadata != null },
                                            exchangeRate = paymentRate
                                        )
                                    } catch (cancelled: kotlinx.coroutines.CancellationException) { throw cancelled }
catch (failure: Exception) {
                                        val alreadyApplied = dao.supplierPaymentsForPurchase(purchaseId).any {
                                            it.externalReference == operationKey
                                        }
                                        if (alreadyApplied) null else throw failure
                                    }
                                }
                                if (result == null) {
                                    message = "Este pago ya estaba registrado; el reintento duplicado fue rechazado."
                                } else when (result) {
                                    is com.gestiopro.app.domain.PaymentValidation.Accepted -> message = "Pago registrado. Saldo pendiente: " + money(result.result.remaining.value)
                                    else -> error("No se pudo registrar el pago: importe inválido o superior al saldo.")
                                }
                                refresh++
                            }
                        }
                        item { Text("Compras pendientes: " + payables.size, color = Color.White, fontWeight = FontWeight.Bold) }
                        if (payables.isEmpty()) item { PanelCard("Sin cuentas pendientes", "No hay compras con saldo pendiente.") }
                        items(payables, key = { it.id }) { purchase ->
                            SupplierPayableHistoryCard(purchase, suppliers.firstOrNull { it.id == purchase.supplierId }?.name ?: "Sin proveedor", database.gestionProDao(), refresh)
                        }
                    }
                    Section.CASH_FLOW -> {
                        val r = report
                        val selectedStart = runCatching { LocalDate.parse(reportStartDate) }.getOrNull()
                        val selectedEnd = runCatching { LocalDate.parse(reportEndDate) }.getOrNull()
                        val validRange = selectedStart != null && selectedEnd != null &&
                            !selectedEnd.isBefore(selectedStart) && !selectedEnd.isAfter(LocalDate.now())
                        item {
                            Card(
                                modifier = Modifier.fillMaxWidth(),
                                shape = RoundedCornerShape(20.dp),
                                colors = CardDefaults.cardColors(containerColor = Color.Transparent),
                                border = androidx.compose.foundation.BorderStroke(1.dp, Color(0xFF42D9C8).copy(alpha = 0.38f))
                            ) {
                                Row(
                                    modifier = Modifier.fillMaxWidth()
                                        .background(androidx.compose.ui.graphics.Brush.linearGradient(
                                            listOf(Color(0xFF0C3445), Color(0xFF123B4A), Color(0xFF172B4A))
                                        ))
                                        .padding(horizontal = 16.dp, vertical = 15.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(13.dp)
                                ) {
                                    Box(
                                        modifier = Modifier.size(46.dp)
                                            .background(Color(0xFF42D9C8).copy(alpha = 0.16f), RoundedCornerShape(14.dp)),
                                        contentAlignment = Alignment.Center
                                    ) {
                                        Icon(Icons.Filled.AccountBalanceWallet, contentDescription = null, tint = Color(0xFF7CE9DC), modifier = Modifier.size(25.dp))
                                    }
                                    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                                        Text("Flujo de efectivo", color = Color.White, fontWeight = FontWeight.Bold, fontSize = 17.sp)
                                        Text("Consulta entradas, salidas y movimientos del período.", color = Color(0xFFC2D9E2), fontSize = 12.sp, lineHeight = 17.sp)
                                    }
                                }
                            }
                            OutlinedTextField(
                                value = reportStartDate,
                                onValueChange = { reportStartDate = it.take(10) },
                                label = { Text("Desde (AAAA-MM-DD)") },
                                singleLine = true,
                                modifier = Modifier.fillMaxWidth(),
                                shape = RoundedCornerShape(14.dp),
                                colors = androidx.compose.material3.TextFieldDefaults.colors(
                                    focusedTextColor = Color.White,
                                    unfocusedTextColor = Color.White,
                                    focusedLabelColor = Color(0xFF08DFFF),
                                    unfocusedLabelColor = Muted,
                                    focusedIndicatorColor = Color(0xFF08DFFF),
                                    unfocusedIndicatorColor = Muted.copy(alpha = 0.55f),
                                    cursorColor = Color(0xFF08DFFF),
                                    focusedContainerColor = Navy.copy(alpha = 0.30f),
                                    unfocusedContainerColor = Navy.copy(alpha = 0.18f)
                                )
                            )
                            OutlinedTextField(
                                value = reportEndDate,
                                onValueChange = { reportEndDate = it.take(10) },
                                label = { Text("Hasta (AAAA-MM-DD)") },
                                singleLine = true,
                                modifier = Modifier.fillMaxWidth(),
                                shape = RoundedCornerShape(14.dp),
                                colors = androidx.compose.material3.TextFieldDefaults.colors(
                                    focusedTextColor = Color.White,
                                    unfocusedTextColor = Color.White,
                                    focusedLabelColor = Color(0xFF08DFFF),
                                    unfocusedLabelColor = Muted,
                                    focusedIndicatorColor = Color(0xFF08DFFF),
                                    unfocusedIndicatorColor = Muted.copy(alpha = 0.55f),
                                    cursorColor = Color(0xFF08DFFF),
                                    focusedContainerColor = Navy.copy(alpha = 0.30f),
                                    unfocusedContainerColor = Navy.copy(alpha = 0.18f)
                                )
                            )
                            Text("Se muestran entradas y salidas reales de efectivo. Las ventas y compras no son movimientos de caja hasta que se registra un cobro o pago.", color = Muted, fontSize = 12.sp)
                        }
                        item {
                            PanelCard("Flujo neto en efectivo",
                                r?.let { money(calculateNetCashFlowCents(it.cashCollectionsCents, it.cashRefundsCents, it.cashSupplierPaymentsCents, it.cashExpensesCents, it.cashSupplierRefundsCents)) } ?: "—")
                        }
                        item {
                            PanelCard("Entradas de efectivo",
                                "Cobros de clientes: ${money(r?.cashCollectionsCents ?: 0L)}\nReembolsos de proveedores: ${money(r?.cashSupplierRefundsCents ?: 0L)}")
                        }
                        item {
                            PanelCard("Salidas de efectivo",
                                "Reembolsos a clientes: ${money(r?.cashRefundsCents ?: 0L)}\nPagos a proveedores: ${money(r?.cashSupplierPaymentsCents ?: 0L)}\nGastos pagados en efectivo: ${money(r?.cashExpensesCents ?: 0L)}")
                        }
                        item {
                            PanelCard("Efectivo disponible al ${reportEndDate}",
                                if (r?.cashOpeningConfigured == true)
                                    "Saldo inicial del ${r.cashOpeningBusinessDate}: ${money(r.cashOpeningBalanceCents)}\nSaldo calculado: ${money(r.cashAvailableCents)}"
                                else "No hay saldo inicial registrado antes de la fecha final. Registra una apertura para calcular el efectivo disponible.")
                        }
                        item { ReportSectionHeader("Control de caja y cierres") }
                        item {
                            CashOpeningBalanceEditor(cashOpeningHistory) { operationId, businessDate, amount, note ->
                                withContext(Dispatchers.IO) {
                                    database.gestionProDao().recordCashOpeningBalance(
                                        CashOpeningBalanceEntity(operationId, businessDate, cents(amount), note, LocalDateTime.now().toString())
                                    )
                                }
                                message = "Saldo inicial de caja registrado; el historial conserva las aperturas anteriores."
                                refresh++
                            }
                        }
                        item {
                            PanelCard(
                                "Banco global (incluye saldo sin asignar) al ${reportEndDate}",
                                bankBalanceSnapshot?.let { snapshot ->
                                    if (snapshot.openingConfigured)
                                        "Saldo inicial del ${snapshot.openingBusinessDate}: ${money(snapshot.openingBalanceCents)}\nSaldo calculado: ${money(snapshot.availableCents)}\nIncluye únicamente transferencias registradas desde esa apertura."
                                    else "No hay saldo inicial bancario registrado. Se muestra el movimiento neto de transferencias desde ${BusinessCurrency.symbol()}0; registra una apertura si necesitas incluir un saldo previo."
                                } ?: "No disponible"
                            )
                        }
                        item {
                            BankOpeningBalanceEditor(bankOpeningHistory) { operationId, businessDate, amount, note ->
                                withContext(Dispatchers.IO) {
                                    database.gestionProDao().recordBankOpeningBalance(
                                        BankOpeningBalanceEntity(operationId, businessDate, cents(amount), note, LocalDateTime.now().toString())
                                    )
                                }
                                message = "Saldo inicial bancario registrado; el historial conserva las aperturas anteriores."
                                refresh++
                            }
                        }
                        item {
                            BankAccountsLedgerSettings(
                                accounts = bankAccounts,
                                balances = bankAccountBalances,
                                create = { account ->
                                    withContext(Dispatchers.IO) { database.gestionProDao().createBankAccount(account) }
                                    message = "Cuenta bancaria registrada."
                                    refresh++
                                },
                                deactivate = { accountId ->
                                    withContext(Dispatchers.IO) {
                                        check(database.gestionProDao().deactivateBankAccount(accountId, LocalDateTime.now().toString()) == 1) {
                                            "No se pudo desactivar la cuenta bancaria."
                                        }
                                    }
                                    message = "Cuenta bancaria desactivada. Su historial se conserva."
                                    refresh++
                                },
                                recordOpeningBalance = { opening ->
                                    withContext(Dispatchers.IO) { database.gestionProDao().recordBankAccountOpeningBalance(opening) }
                                    message = "Saldo inicial de la cuenta bancaria registrado."
                                    refresh++
                                }
                            )
                        }
                        item {
                            CashBankTransferEditor(accounts = bankAccounts) { operationId, direction, amount, note, sourceAccountId, destinationAccountId ->
                                val occurredAt = LocalDateTime.now().toString()
                                withContext(Dispatchers.IO) {
                                    database.gestionProDao().recordBankAccountTransfer(
                                        CashBankTransferEntity(
                                            id = operationId,
                                            direction = direction,
                                            amountCents = cents(amount),
                                            occurredAt = occurredAt,
                                            note = note,
                                            createdAt = occurredAt,
                                            sourceBankAccountId = sourceAccountId,
                                            destinationBankAccountId = destinationAccountId
                                        ),
                                        BusinessCurrency.code
                                    )
                                }
                                message = when (direction) {
                                    "CASH_TO_BANK" -> "Depósito registrado en la cuenta bancaria seleccionada."
                                    "BANK_TO_CASH" -> "Retiro registrado desde la cuenta bancaria seleccionada."
                                    else -> "Transferencia entre cuentas bancarias registrada."
                                }
                                refresh++
                            }
                        }
                        item {
                            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                                Text("Movimientos bancarios · Transferencias", color = Color.White, fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f))
                                TextButton(onClick = { bankHistoryExpanded = !bankHistoryExpanded }) { Text(if (bankHistoryExpanded) "Ocultar" else "Mostrar", color = Blue) }
                            }
                        }
                        if (bankHistoryExpanded) {
                            if (!validRange) item { PanelCard("Rango inválido", "Introduce fechas válidas; la fecha final no puede ser anterior a la inicial ni futura.") }
                            else if (bankTransactions.isEmpty()) item { PanelCard("Sin movimientos bancarios", "No hay transferencias, pagos, gastos ni reembolsos bancarios en este período.") }
                            items(historyPage(bankTransactions, bankMovementPageIndex), key = { it.operationType + it.referenceId + it.occurredAt }) { row ->
                            PanelCard(
                                row.operationType + " · " + row.counterparty,
                                "${row.occurredAt.replace('T', ' ')}\n${row.details}\nImpacto en banco: ${money(row.impactCents)}\nSaldo después: ${money(row.balanceAfterCents)}"
                            )
                        }
                        }
                        if (bankHistoryExpanded && bankTransactions.isNotEmpty()) item {
                            HistoryPaginationBar(
                                pageIndex = bankMovementPageIndex,
                                total = bankTransactions.size,
                                pageSize = LEDGER_PAGE_SIZE,
                                onPrevious = { bankMovementPageIndex = (bankMovementPageIndex - 1).coerceAtLeast(0) },
                                onNext = { bankMovementPageIndex++ }
                            )
                        }
                        item {
                            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                                Text("Movimientos reales de efectivo", color = Color.White, fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f))
                                TextButton(onClick = { cashHistoryExpanded = !cashHistoryExpanded }) { Text(if (cashHistoryExpanded) "Ocultar" else "Mostrar", color = Blue) }
                            }
                        }
                        if (cashHistoryExpanded) {
                            if (!validRange) item { PanelCard("Rango inválido", "Introduce fechas válidas; la fecha final no puede ser anterior a la inicial ni futura.") }
                            else if (cashTransactions.isEmpty()) item { PanelCard("Sin movimientos de efectivo", "No hay cobros, pagos, gastos ni reembolsos clasificados como efectivo en este período.") }
                            items(historyPage(cashTransactions.asReversed(), cashMovementPageIndex), key = { it.operationType + it.referenceId + it.occurredAt }) { row ->
                            PanelCard(
                                row.operationType + " · " + row.counterparty,
                                "${row.occurredAt.replace('T', ' ')}\n${row.details}\nImpacto en efectivo: ${money(row.cashImpactCents)}"
                            )
                        }
                        }
                        if (cashHistoryExpanded && cashTransactions.isNotEmpty()) item {
                            HistoryPaginationBar(
                                pageIndex = cashMovementPageIndex,
                                total = cashTransactions.size,
                                pageSize = LEDGER_PAGE_SIZE,
                                onPrevious = { cashMovementPageIndex = (cashMovementPageIndex - 1).coerceAtLeast(0) },
                                onNext = { cashMovementPageIndex++ }
                            )
                        }
                        if (cashHistoryExpanded) item {
                            Text("Consulta todo el historial del rango seleccionado con Anterior y Siguiente. El saldo inicial se utiliza para calcular el efectivo disponible, pero no oculta pagos ni otros movimientos. Las transferencias y tarjetas no modifican el efectivo físico.", color = Muted, fontSize = 13.sp, lineHeight = 19.sp)
                            OutlinedButton(onClick = { refresh++ }, modifier = Modifier.fillMaxWidth(), shape = RoundedCornerShape(14.dp), border = androidx.compose.foundation.BorderStroke(1.dp, Blue.copy(alpha = 0.75f)), colors = ButtonDefaults.outlinedButtonColors(contentColor = Blue), contentPadding = PaddingValues(horizontal = 18.dp, vertical = 13.dp)) { Text("Actualizar flujo de efectivo", fontWeight = FontWeight.Bold, maxLines = 2, softWrap = true, textAlign = androidx.compose.ui.text.style.TextAlign.Center) }
                            OutlinedButton(onClick = { section = Section.REPORTS }, modifier = Modifier.fillMaxWidth(), shape = RoundedCornerShape(14.dp), border = androidx.compose.foundation.BorderStroke(1.dp, Blue.copy(alpha = 0.75f)), colors = ButtonDefaults.outlinedButtonColors(contentColor = Blue), contentPadding = PaddingValues(horizontal = 18.dp, vertical = 13.dp)) { Text("Abrir reportes completos", fontWeight = FontWeight.Bold, maxLines = 2, softWrap = true, textAlign = androidx.compose.ui.text.style.TextAlign.Center) }
                        }
                    }
                    Section.REPORTS -> {
                        val r = report
                        val selectedReportStart = runCatching { LocalDate.parse(reportStartDate) }.getOrNull()
                        val selectedReportEnd = runCatching { LocalDate.parse(reportEndDate) }.getOrNull()
                        val validReportRange = selectedReportStart != null && selectedReportEnd != null &&
                            !selectedReportEnd.isBefore(selectedReportStart) && !selectedReportEnd.isAfter(LocalDate.now())
                        item { ReportSectionHeader("Resumen financiero del período") }
                        item {
                            val wideReportFilters = LocalConfiguration.current.screenWidthDp >= 600
                            if (wideReportFilters) {
                                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                                    ReportDateInput(
                                        value = reportStartDate,
                                        onValueChange = { reportStartDate = it.take(10) },
                                        label = "Desde (AAAA-MM-DD)",
                                        modifier = Modifier.weight(1f)
                                    )
                                    ReportDateInput(
                                        value = reportEndDate,
                                        onValueChange = { reportEndDate = it.take(10) },
                                        label = "Hasta (AAAA-MM-DD)",
                                        modifier = Modifier.weight(1f)
                                    )
                                }
                            } else {
                                Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                    ReportDateInput(
                                        value = reportStartDate,
                                        onValueChange = { reportStartDate = it.take(10) },
                                        label = "Desde (AAAA-MM-DD)",
                                        modifier = Modifier.fillMaxWidth()
                                    )
                                    ReportDateInput(
                                        value = reportEndDate,
                                        onValueChange = { reportEndDate = it.take(10) },
                                        label = "Hasta (AAAA-MM-DD)",
                                        modifier = Modifier.fillMaxWidth()
                                    )
                                }
                            }
                            ReportDateQuickRanges { start, end ->
                                reportStartDate = start.toString()
                                reportEndDate = end.toString()
                            }
                            Text("El rango incluye ambas fechas. Ventas, cobros, compras, pagos, gastos y utilidad se calculan dentro del período; los saldos por cobrar y pagar corresponden al cierre del último día seleccionado.", color = Muted, fontSize = 13.sp, lineHeight = 19.sp)
                            Text("Los archivos PDF y CSV incluyen el detalle de cada operación, sus artículos y el cliente o proveedor. En CSV puedes filtrar por columnas y revisar el historial completo.", color = Muted, fontSize = 13.sp, lineHeight = 19.sp)
                        }
                        item {
                            PanelCard(
                                "Reporte por rango de fechas",
                                if (validReportRange) "$reportStartDate al $reportEndDate" else "Introduce fechas válidas; la fecha final no puede ser anterior a la inicial ni futura."
                            )
                        }


                        item { ReportSectionHeader("Indicadores clave del período") }
                        item {
                            val wideFinancialCards = LocalConfiguration.current.screenWidthDp >= 600
                            if (wideFinancialCards) {
                                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                                        Metric("Ventas netas", r?.let { money(it.salesCents) } ?: "—", Modifier.weight(1f), Blue, compact = true)
                                        Metric("Cobros recibidos", r?.let { money(it.collectionsCents) } ?: "—", Modifier.weight(1f), Green, compact = true)
                                    }
                                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                                        Metric("Compras netas", r?.let { money(it.purchasesCents) } ?: "—", Modifier.weight(1f), Gold, compact = true)
                                        Metric("Pagos a proveedores", r?.let { money(it.supplierPaymentsCents) } ?: "—", Modifier.weight(1f), Red, compact = true)
                                    }
                                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                                        Metric("Reembolsos de proveedores", r?.let { money(it.supplierRefundsCents) } ?: "—", Modifier.weight(1f), Green, compact = true)
                                        Metric("Gastos operativos", r?.let { money(it.expensesCents) } ?: "—", Modifier.weight(1f), Color(0xFF9C83FF), compact = true)
                                    }
                                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                                        Metric("Reembolsos a clientes", r?.let { money(it.refundsCents) } ?: "—", Modifier.weight(1f), Red, compact = true)
                                        Spacer(Modifier.weight(1f))
                                    }
                                }
                            } else {
                                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                    Metric("Ventas netas", r?.let { money(it.salesCents) } ?: "—", Modifier.fillMaxWidth(), Blue)
                                    Metric("Cobros recibidos (todos los medios)", r?.let { money(it.collectionsCents) } ?: "—", Modifier.fillMaxWidth(), Green)
                                    Metric("Compras netas", r?.let { money(it.purchasesCents) } ?: "—", Modifier.fillMaxWidth(), Gold)
                                    Metric("Pagos a proveedores (todos los medios)", r?.let { money(it.supplierPaymentsCents) } ?: "—", Modifier.fillMaxWidth(), Red)
                                    Metric("Reembolsos de proveedores", r?.let { money(it.supplierRefundsCents) } ?: "—", Modifier.fillMaxWidth(), Green)
                                    Metric("Gastos operativos", r?.let { money(it.expensesCents) } ?: "—", Modifier.fillMaxWidth(), Color(0xFF9C83FF))
                                    Metric("Reembolsos a clientes", r?.let { money(it.refundsCents) } ?: "—", Modifier.fillMaxWidth(), Red)
                                }
                            }
                        }
                        item { ReportSectionHeader("Conciliación y resultados") }
                        item {
                            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                    Text("Desglose por medios de pago", color = Color.White, fontWeight = FontWeight.SemiBold)
                                    Text("Consulta efectivo, transferencias y operaciones históricas sin clasificar.", color = Muted, fontSize = 12.sp)
                                }
                                TextButton(onClick = { reportBreakdownsExpanded = !reportBreakdownsExpanded }) {
                                    Text(if (reportBreakdownsExpanded) "Ocultar" else "Ver detalle", color = Blue)
                                }
                            }
                        }
                        if (reportBreakdownsExpanded) item { PanelCard("Desglose de cobros", "Efectivo: " + money(r?.cashCollectionsCents ?: 0L) + "\nTransferencia, tarjeta y otros: " + money(r?.nonCashCollectionsCents ?: 0L) + "\nHistóricos sin clasificar: " + money(r?.unclassifiedCollectionsCents ?: 0L)) }


                        if (reportBreakdownsExpanded) item { PanelCard("Desglose de pagos a proveedores", "Efectivo: " + money(r?.cashSupplierPaymentsCents ?: 0L) + "\nTransferencia, tarjeta y otros: " + money(r?.nonCashSupplierPaymentsCents ?: 0L) + "\nHistóricos sin clasificar: " + money(r?.unclassifiedSupplierPaymentsCents ?: 0L)) }
                        if (reportBreakdownsExpanded) item { PanelCard("Desglose de gastos", "Efectivo: " + money(r?.cashExpensesCents ?: 0L) + "\nTransferencia, tarjeta y otros: " + money(r?.nonCashExpensesCents ?: 0L) + "\nSin clasificar: " + money(r?.unclassifiedExpensesCents ?: 0L)) }

                        if (reportBreakdownsExpanded) item { PanelCard("Métodos de reembolso de proveedores", "Efectivo: " + money(r?.cashSupplierRefundsCents ?: 0L) + "\nTransferencia, tarjeta y otros: " + money(r?.nonCashSupplierRefundsCents ?: 0L) + "\nSin clasificar: " + money(r?.unclassifiedSupplierRefundsCents ?: 0L)) }


                        if (reportBreakdownsExpanded) item { PanelCard("Métodos de reembolso a clientes", "Efectivo: " + money(r?.cashRefundsCents ?: 0L) + "\nTransferencia, tarjeta y otros: " + money(r?.nonCashRefundsCents ?: 0L) + "\nSin clasificar: " + money(r?.unclassifiedRefundsCents ?: 0L)) }

                        item {
                            val currencyGroups = reportCurrencyMetadata.groupBy { it.currencyCode }.toSortedMap()
                            PanelCard(
                                "Operaciones por moneda original",
                                if (currencyGroups.isEmpty()) {
                                    "No hay operaciones con moneda explícita registradas en este período. Los movimientos históricos sin metadata permanecen sin moneda asignada."
                                } else {
                                    currencyGroups.entries.joinToString("\n\n") { (code, rows) ->
                                        val fractionDigits = runCatching {
                                            java.util.Currency.getInstance(code).defaultFractionDigits.coerceAtLeast(0)
                                        }.getOrDefault(2)
                                        val byType = rows.groupBy { it.referenceType }.toSortedMap()
                                        val details = byType.entries.joinToString("\n") { (type, operations) ->
                                            val knownAmounts = operations.mapNotNull { it.originalAmountMinorUnits }
                                            val amountText = if (knownAmounts.isEmpty()) {
                                                "importe original no disponible"
                                            } else {
                                                val total = knownAmounts.fold(0L) { sum, amount -> Math.addExact(sum, amount) }
                                                BigDecimal.valueOf(total, fractionDigits).toPlainString() + " " + code +
                                                    (if (knownAmounts.size < operations.size) " · ${operations.size - knownAmounts.size} sin importe" else "")
                                            }
                                            "$type: $amountText · ${operations.size} registro(s)"
                                        }
                                        "$code\n$details"
                                    } + "\n\nImportes originales por tipo de operación. No sumes categorías entre sí: una venta, su cobro y una reversión son registros distintos. Los registros históricos sin metadata no se asignan automáticamente."
                                }
                            )
                        }
                        item {
                            val p = profit
                            val gross = if (p == null) "—" else if (p.profitReliable) money(p.grossProfitCents) else "No disponible: costos históricos incompletos"
                            val operating = if (p == null || r == null) "—" else if (p.profitReliable) money(calculateOperatingResultCents(p.grossProfitCents, r.expensesCents)) else "No disponible"
                            PanelCard("Resultado del período", "Utilidad bruta estimada: $gross\nDespués de gastos registrados: $operating. No incluye impuestos ni costos no registrados.")
                        }
                        item {
                            val cashNet = r?.let { calculateNetCashFlowCents(it.cashCollectionsCents, it.cashRefundsCents, it.cashSupplierPaymentsCents, it.cashExpensesCents, it.cashSupplierRefundsCents) }
                            PanelCard("Flujo de efectivo identificado", (cashNet?.let { money(it) } ?: "—") + "\nIncluye únicamente cobros, reembolsos, pagos y gastos clasificados como efectivo. No equivale a utilidad contable.")
                        }
                        item {
                            PanelCard(
                                "Efectivo disponible al $reportEndDate",
                                if (r?.cashOpeningConfigured == true) {
                                    "Saldo inicial del ${r.cashOpeningBusinessDate}: ${money(r.cashOpeningBalanceCents)}\nEfectivo disponible: ${money(r.cashAvailableCents)}\nCalculado con movimientos en efectivo desde esa apertura."
                                } else {
                                    "No hay un saldo inicial de caja registrado antes de esa fecha. Regístralo para calcular el efectivo disponible sin confundirlo con el flujo neto del período."
                                }
                            )
                        }
                        item {
                            CashOpeningBalanceEditor(cashOpeningHistory) { operationId, businessDate, amount, note ->
                                withContext(Dispatchers.IO) {
                                    database.gestionProDao().recordCashOpeningBalance(
                                        CashOpeningBalanceEntity(
                                            operationId,
                                            businessDate,
                                            cents(amount),
                                            note,
                                            LocalDateTime.now().toString()
                                        )
                                    )
                                }
                                message = "Saldo inicial de caja registrado. El historial conserva las aperturas anteriores."
                                refresh++
                            }
                        }
                        item { PanelCard("Saldos pendientes al cierre del período", "Por cobrar: " + money(r?.receivablesCents ?: 0L) + " · Por pagar: " + money(r?.payablesCents ?: 0L)) }
                        item {
                            val closed = previousClosing
                            PanelCard(
                                "Cierre del mes anterior",
                                if (closed == null) "Período $previousMonth pendiente de cierre."
                                else "Cerrado: ${closed.closedAt.take(10)} · Ventas netas: ${money(closed.salesTotalCents)} · Cobros: ${money(closed.collectionsCents)} · Compras netas: ${money(closed.purchasesTotalCents)} · Reembolsos proveedor: ${money(closed.supplierRefundsCents)} · Gastos: ${money(closed.expensesTotalCents)} · Reembolsos: ${money(closed.refundsTotalCents)} · Flujo neto: ${money(closed.netCashFlowCents)} · Resultado bruto: " +
                                    if (closed.profitReliable) money(closed.grossProfitCents) + " · Después de gastos: " + money(calculateOperatingResultCents(closed.grossProfitCents, closed.expensesTotalCents)) else "No disponible: existen costos históricos sin verificar."
                            )
                        }
                        if (previousClosing != null) {
                            item {
                                val snapshot = previousClosingCurrencyBreakdown
                                val snapshotText = if (snapshot.isEmpty()) {
                                    "Este cierre no contiene desglose multimoneda guardado. Los cierres históricos anteriores a esta función no se reconstruyen ni se les asigna moneda."
                                } else snapshot.joinToString("\n") { row ->
                                    val digits = java.util.Currency.getInstance(row.currencyCode).defaultFractionDigits.coerceAtLeast(0)
                                    val original = row.originalAmountMinorUnits?.let {
                                        BigDecimal.valueOf(it, digits).toPlainString() + " " + row.currencyCode
                                    } ?: "importe original incompleto/no disponible"
                                    val base = row.baseAmountCents?.let {
                                        BigDecimal.valueOf(it, 2).toPlainString() + " " + (row.baseCurrencyCode ?: "")
                                    } ?: "equivalente base no disponible"
                                    "${row.referenceType}: $original · $base · ${row.recordCount} registro(s)"
                                } + "\n\nDesglose inmutable capturado al cerrar el período. Las categorías representan tipos de operación distintos y no deben sumarse entre sí."
                                PanelCard("Desglose multimoneda del cierre", snapshotText)
                            }
                        }
                        item {
                            OutlinedTextField(
                                value = closingMonth,
                                onValueChange = { closingMonth = it.take(7) },
                                label = { Text("Mes a cerrar (AAAA-MM)") },
                                singleLine = true,
                                modifier = Modifier.fillMaxWidth(),
                                shape = RoundedCornerShape(14.dp),
                                colors = androidx.compose.material3.TextFieldDefaults.colors(
                                    focusedTextColor = Color.White,
                                    unfocusedTextColor = Color.White,
                                    focusedLabelColor = Blue,
                                    unfocusedLabelColor = Muted,
                                    focusedIndicatorColor = Blue,
                                    unfocusedIndicatorColor = Muted.copy(alpha = 0.55f),
                                    cursorColor = Blue,
                                    focusedContainerColor = Navy.copy(alpha = 0.30f),
                                    unfocusedContainerColor = Navy.copy(alpha = 0.18f)
                                )
                            )
                            val validMonth = runCatching {
                                closingMonth.matches(Regex("\\d{4}-\\d{2}")) &&
                                    LocalDate.parse("$closingMonth-01").isBefore(LocalDate.now().withDayOfMonth(1))
                            }.getOrDefault(false)
                            val alreadyClosed = closingHistory.any { it.month == closingMonth }
                            OutlinedButton(
                                onClick = {
                                    val selectedMonth = closingMonth
                                    transferScope.launch {
                                        try {
                                            val result = withContext(Dispatchers.IO) {
                                                database.gestionProDao().closePeriod(selectedMonth, LocalDateTime.now().toString())
                                            }
                                            if (result.month == previousMonth) previousClosing = result
                                            message = if (result.profitReliable) "Cierre $selectedMonth registrado con costos verificables."
                                                else "Cierre $selectedMonth registrado; utilidad bruta marcada como no disponible por costos históricos incompletos."
                                            failure = null
                                            refresh++
                                        } catch (cancelled: kotlinx.coroutines.CancellationException) { throw cancelled }
catch (error: Exception) {
                                            failure = error.message ?: "No se pudo cerrar el período."
                                        }
                                    }
                                },
                                enabled = validMonth && !alreadyClosed && !transferBusy,
                                modifier = Modifier.fillMaxWidth(),
                                shape = RoundedCornerShape(14.dp),
                                border = androidx.compose.foundation.BorderStroke(1.dp, Blue.copy(alpha = 0.75f)),
                                colors = ButtonDefaults.outlinedButtonColors(contentColor = Blue),
                                contentPadding = PaddingValues(horizontal = 18.dp, vertical = 14.dp)
                            ) {
                                Text(
                                    if (alreadyClosed) "Período ya cerrado" else "Cerrar $closingMonth",
                                    fontWeight = FontWeight.Bold
                                )
                            }
                            Text("Puedes cerrar cualquier mes anterior que todavía no tenga un cierre registrado.", color = Muted, fontSize = 12.sp)
                        }
                        item { PanelCard("Copias de seguridad", "El archivo contiene datos personales y financieros: guárdalo de forma privada. La restauración valida integridad, tablas y versión de esquema; reemplaza los datos actuales.") }
                        item {
                            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                OutlinedButton(onClick = { backupPassword = ""; backupPasswordConfirm = ""; showBackupPasswordDialog = true }, enabled = !transferBusy, modifier = Modifier.weight(1f), shape = RoundedCornerShape(14.dp), border = androidx.compose.foundation.BorderStroke(1.dp, Color(0xFFB58AFF).copy(alpha = 0.78f)), colors = ButtonDefaults.outlinedButtonColors(contentColor = Color(0xFFD0B5FF)), contentPadding = PaddingValues(horizontal = 10.dp, vertical = 13.dp)) { Text("Crear respaldo cifrado", fontWeight = FontWeight.Bold, maxLines = 2, textAlign = androidx.compose.ui.text.style.TextAlign.Center) }
                                OutlinedButton(onClick = { restorePassword = ""; showRestorePasswordDialog = true }, enabled = !transferBusy, modifier = Modifier.weight(1f), shape = RoundedCornerShape(14.dp), border = androidx.compose.foundation.BorderStroke(1.dp, Color(0xFFB58AFF).copy(alpha = 0.78f)), colors = ButtonDefaults.outlinedButtonColors(contentColor = Color(0xFFD0B5FF)), contentPadding = PaddingValues(horizontal = 10.dp, vertical = 13.dp)) { Text("Restaurar respaldo", fontWeight = FontWeight.Bold, maxLines = 2, textAlign = androidx.compose.ui.text.style.TextAlign.Center) }
                            }
                        }
                        item {
                            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                    Text("Auxiliares y antigüedad de cartera", color = Color.White, fontWeight = FontWeight.SemiBold)
                                    Text("Inventario, cuentas por cobrar y cuentas por pagar.", color = Muted, fontSize = 12.sp)
                                }
                                TextButton(onClick = { reportAuxiliariesExpanded = !reportAuxiliariesExpanded }) {
                                    Text(if (reportAuxiliariesExpanded) "Ocultar" else "Ver detalle", color = Blue)
                                }
                            }
                        }
                        if (reportAuxiliariesExpanded) {
                        item {
                            ReportSectionHeader("Auxiliar de movimientos de inventario")
                            Text("Entradas y salidas registradas en el historial real de inventario, dentro del rango seleccionado.", color = Muted, fontSize = 12.sp)
                            if (reportAuxiliariesLoading) {
                                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    CircularProgressIndicator(modifier = Modifier.size(18.dp), color = Blue, strokeWidth = 2.dp)
                                    Text("Cargando movimientos de inventario y cartera…", color = Muted, fontSize = 12.sp)
                                }
                            }
                        }
                        item {
                            val incoming = inventoryReportRows.filter { it.direction == "IN" }.sumOf { it.quantityMilliUnits }
                            val outgoing = inventoryReportRows.filter { it.direction == "OUT" }.sumOf { it.quantityMilliUnits }
                            PanelCard(
                                "Resumen de inventario · página " + (inventoryReportPage + 1),
                                "Entradas en esta página: " + quantity(incoming) + "\nSalidas en esta página: " + quantity(outgoing) +
                                    "\nAjustes de costo en esta página: " +
                                    inventoryReportRows.count { it.direction == "NONE" } +
                                    "\nMovimientos del período: " + inventoryReportTotal
                            )
                        }
                        if (!reportAuxiliariesLoading && inventoryReportRows.isEmpty()) item {
                            PanelCard("Sin movimientos en el período", "No se encontraron entradas ni salidas de inventario entre $reportStartDate y $reportEndDate.")
                        }
                        items(inventoryReportRows, key = { it.movementId }) { movement ->
                            val movementLabel = when (movement.movementType) {
                                "OPENING_BALANCE" -> "Existencia inicial"
                                "PURCHASE" -> "Compra"
                                "SALE" -> "Venta"
                                "SALE_CANCEL" -> "Anulación de venta"
                                "PURCHASE_CANCEL" -> "Anulación de compra"
                                "PRODUCTION" -> "Producción propia"
                                "PRODUCTION_CONSUMPTION" -> "Consumo de producción"
                                "ADJUSTMENT" -> "Ajuste manual"
                                "SALE_RETURN" -> "Devolución de cliente"
                                "PURCHASE_RETURN" -> "Devolución a proveedor"
                                else -> movement.movementType.replace('_', ' ').lowercase().replaceFirstChar { it.uppercase() }
                            }
                            PanelCard(
                                movement.productName + " · " + movementLabel,
                                "${movement.createdAt.replace('T', ' ')}\n${movement.direction}: ${quantity(movement.quantityMilliUnits)} unidades" +
                                    "\nExistencia: ${quantity(movement.balanceBeforeMilliUnits)} → ${quantity(movement.balanceAfterMilliUnits)}" +
                                    "\n${movement.reference}"
                            )
                        }
                        if (inventoryReportTotal > 100) item {
                            Row(
                                Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                OutlinedButton(
                                    onClick = { inventoryReportPage = (inventoryReportPage - 1).coerceAtLeast(0) },
                                    enabled = inventoryReportPage > 0,
                                    modifier = Modifier.weight(1f)
                                ) { Text("Anterior") }
                                Text(
                                    "Página ${inventoryReportPage + 1} de ${(inventoryReportTotal + 99) / 100}",
                                    color = Muted,
                                    fontSize = 12.sp
                                )
                                OutlinedButton(
                                    onClick = { inventoryReportPage++ },
                                    enabled = (inventoryReportPage + 1) * 100 < inventoryReportTotal,
                                    modifier = Modifier.weight(1f)
                                ) { Text("Siguiente") }
                            }
                        }
                        item {
                            ReportSectionHeader("Auxiliar de cuentas por cobrar (CxC)")
                            Text("Cartera vigente calculada a la fecha de hoy: facturas con vencimiento y saldos iniciales, con abonos y días de mora o antigüedad. No está limitada al rango de fechas del inventario.", color = Muted, fontSize = 13.sp, lineHeight = 19.sp)
                        }
                        item {
                            val outstanding = receivablesAgingRows.sumOf { it.balanceCents }
                            val overdue = receivablesAgingRows.filter { it.overdueDays > 0 }.sumOf { it.balanceCents }
                            PanelCard(
                                "Resumen de cuentas por cobrar",
                                "Saldo pendiente total: ${money(outstanding)}\nSaldo vencido o con antigüedad: ${money(overdue)}\nRegistros pendientes: ${receivablesAgingRows.size}\nFecha de cálculo de mora y antigüedad: ${LocalDate.now()}"
                            )
                        }
                        if (!reportAuxiliariesLoading && receivablesAgingRows.isEmpty()) item {
                            PanelCard("Cartera al día", "No hay registros con saldo pendiente.")
                        }
                        receivablesAgingRows.groupBy { it.customerId ?: "direct:${it.saleId}" }.values.forEach { customerRows ->
                            val customerName = customerRows.first().customerName
                            item {
                                PanelCard(
                                    customerName,
                                    "Saldo pendiente: ${money(customerRows.sumOf { it.balanceCents })} · Registros: ${customerRows.size}"
                                )
                            }
                            items(customerRows, key = { it.saleId }) { row ->
                                val isOpeningDebt = row.sourceType == "Saldo inicial"
                                val agingStatus = when {
                                    isOpeningDebt && row.overdueDays > 0 -> "ANTIGÜEDAD: ${row.overdueDays} días"
                                    isOpeningDebt -> "Saldo inicial reciente"
                                    row.dueDate == null -> "Sin fecha de vencimiento"
                                    row.overdueDays > 0 -> "EN MORA: ${row.overdueDays} días"
                                    row.dueDate.take(10) == LocalDate.now().toString() -> "Vence hoy"
                                    else -> "Al día"
                                }
                                PanelCard(
                                    (if (isOpeningDebt) "Saldo inicial" else "Factura ${row.saleId.take(10)}") + " · $agingStatus",
                                    (if (isOpeningDebt) "Fecha del saldo inicial: " else "Venta: ") + row.saleDate.take(10) +
                                        (if (isOpeningDebt) "" else "\nVencimiento: ${row.dueDate ?: "No definido"}") +
                                        "\nTotal: ${money(row.totalCents)} · Abonado: ${money(row.paidCents)}" +
                                        "\nSaldo pendiente: ${money(row.balanceCents)}"
                                )
                            }
                        }

                        item {
                            ReportSectionHeader("Auxiliar de cuentas por pagar (CxP)")
                            Text("Cartera pendiente por proveedor calculada a hoy: facturas y saldos iniciales, con abonos, reversiones y días de atraso. No modifica los saldos contables.", color = Muted, fontSize = 13.sp, lineHeight = 19.sp)
                        }
                        item {
                            val outstanding = payablesAgingRows.sumOf { it.balanceCents }
                            val overdue = payablesAgingRows.filter { it.overdueDays > 0 }.sumOf { it.balanceCents }
                            PanelCard(
                                "Resumen de cuentas por pagar",
                                "Saldo pendiente total: ${money(outstanding)}\nSaldo vencido: ${money(overdue)}\nRegistros pendientes: ${payablesAgingRows.size}\nFecha de cálculo: ${LocalDate.now()}"
                            )
                        }
                        if (!reportAuxiliariesLoading && payablesAgingRows.isEmpty()) item {
                            PanelCard("Cuentas por pagar al día", "No hay registros con saldo pendiente.")
                        }
                        payablesAgingRows.groupBy { it.supplierId ?: "unassigned:${it.purchaseId}" }.values.forEach { supplierRows ->
                            item {
                                PanelCard(
                                    supplierRows.first().supplierName,
                                    "Saldo pendiente: ${money(supplierRows.sumOf { it.balanceCents })} · Registros: ${supplierRows.size}"
                                )
                            }
                            items(supplierRows, key = { it.purchaseId }) { row ->
                                val opening = row.sourceType == "Saldo inicial"
                                val status = when {
                                    opening && row.overdueDays > 0 -> "ANTIGÜEDAD: ${row.overdueDays} días"
                                    opening -> "Saldo inicial reciente"
                                    row.dueDate == null -> "Sin fecha de vencimiento"
                                    row.overdueDays > 0 -> "EN MORA: ${row.overdueDays} días"
                                    row.dueDate.take(10) == LocalDate.now().toString() -> "Vence hoy"
                                    else -> "Al día"
                                }
                                PanelCard(
                                    (if (opening) "Saldo inicial" else "Compra ${row.purchaseId.take(10)}") + " · " + status,
                                    (if (opening) "Fecha del saldo inicial: " else "Compra: ") + row.purchaseDate.take(10) +
                                        (if (opening) "" else "\nVencimiento: ${row.dueDate ?: "No definido"}") +
                                        "\nTotal: ${money(row.totalCents)} · Abonado: ${money(row.paidCents)}" +
                                        "\nSaldo pendiente: ${money(row.balanceCents)}"
                                )
                            }
                        }

                        }
                        item {
                            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                                Text("Historial de cierres · ${closingHistory.size}", color = Color.White, fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f))
                                TextButton(onClick = { closingHistoryExpanded = !closingHistoryExpanded }) { Text(if (closingHistoryExpanded) "Ocultar" else "Mostrar", color = Blue) }
                            }
                        }
                        if (closingHistoryExpanded) {
                            if (closingHistory.isEmpty()) item { PanelCard("Sin cierres anteriores", "Los cierres confirmados aparecerán aquí y conservarán sus cifras aunque continúen las operaciones de meses posteriores.") }
                            items(closingHistory, key = { it.id }) { closing ->
                            PanelCard(
                                closing.month,
                                "Cerrado: ${closing.closedAt.take(10)} · Ventas netas: ${money(closing.salesTotalCents)} · Cobros: ${money(closing.collectionsCents)} · Compras netas: ${money(closing.purchasesTotalCents)} · Reembolsos proveedor: ${money(closing.supplierRefundsCents)} · Gastos: ${money(closing.expensesTotalCents)} · Reembolsos: ${money(closing.refundsTotalCents)} · Flujo neto: ${money(closing.netCashFlowCents)} · Resultado bruto: " +
                                    if (closing.profitReliable) money(closing.grossProfitCents) + " · Después de gastos: " + money(calculateOperatingResultCents(closing.grossProfitCents, closing.expensesTotalCents)) else "No disponible por costos históricos no verificados."
                            )
                        }
                        }
                        item {
                            ReportSectionHeader("Exportaciones del reporte")
                            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                Button(onClick = { refresh++ }, modifier = Modifier.weight(1f), shape = RoundedCornerShape(14.dp), colors = ButtonDefaults.buttonColors(containerColor = Blue, contentColor = Navy), contentPadding = PaddingValues(horizontal = 10.dp, vertical = 13.dp)) { Text("Actualizar", fontWeight = FontWeight.ExtraBold) }
                                OutlinedButton(onClick = { onExternalPickerStarted(); try { reportExportLauncher.launch("PrimordiaSyn-reporte-" + reportStartDate + "-al-" + reportEndDate + ".csv") } catch (cancelled: kotlinx.coroutines.CancellationException) { throw cancelled }
catch (error: Exception) { onExternalPickerFinished(); failure = error.message ?: "No se pudo abrir el selector para exportar CSV." } }, enabled = r != null && profit != null && validReportRange, modifier = Modifier.weight(1f), shape = RoundedCornerShape(14.dp), border = androidx.compose.foundation.BorderStroke(1.dp, Green.copy(alpha = 0.78f)), colors = ButtonDefaults.outlinedButtonColors(contentColor = Green), contentPadding = PaddingValues(horizontal = 10.dp, vertical = 13.dp)) { Text("CSV", fontWeight = FontWeight.Bold) }
                                OutlinedButton(onClick = { onExternalPickerStarted(); try { reportPdfLauncher.launch("PrimordiaSyn-reporte-" + reportStartDate + "-al-" + reportEndDate + ".pdf") } catch (cancelled: kotlinx.coroutines.CancellationException) { throw cancelled }
catch (error: Exception) { onExternalPickerFinished(); failure = error.message ?: "No se pudo abrir el selector para exportar PDF." } }, enabled = r != null && profit != null && validReportRange, modifier = Modifier.weight(1f), shape = RoundedCornerShape(14.dp), border = androidx.compose.foundation.BorderStroke(1.dp, Red.copy(alpha = 0.78f)), colors = ButtonDefaults.outlinedButtonColors(contentColor = Color(0xFFFF8798)), contentPadding = PaddingValues(horizontal = 10.dp, vertical = 13.dp)) { Text("PDF", fontWeight = FontWeight.Bold) }
                            }
                        }
                        item {
                            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                OutlinedButton(
                                    onClick = {
                                        onExternalPickerStarted()
                                        try { inventoryCsvLauncher.launch("PrimordiaSyn-inventario-" + reportStartDate + "-al-" + reportEndDate + ".csv") }
                                        catch (cancelled: kotlinx.coroutines.CancellationException) { throw cancelled }
catch (error: Exception) { onExternalPickerFinished(); failure = error.message ?: "No se pudo abrir el selector del inventario." }
                                    },
                                    enabled = !transferBusy && !reportAuxiliariesLoading && validReportRange,
                                    modifier = Modifier.fillMaxWidth(),
                                    shape = RoundedCornerShape(14.dp),
                                    border = androidx.compose.foundation.BorderStroke(1.dp, Green.copy(alpha = 0.72f)),
                                    colors = ButtonDefaults.outlinedButtonColors(contentColor = Green),
                                    contentPadding = PaddingValues(horizontal = 16.dp, vertical = 13.dp)
                                ) { Text("Exportar entradas y salidas de inventario (CSV)", fontWeight = FontWeight.Bold, maxLines = 2, softWrap = true, textAlign = androidx.compose.ui.text.style.TextAlign.Center) }
                                OutlinedButton(
                                    onClick = {
                                        onExternalPickerStarted()
                                        try { receivablesCsvLauncher.launch("PrimordiaSyn-auxiliar-CxC-" + LocalDate.now() + ".csv") }
                                        catch (cancelled: kotlinx.coroutines.CancellationException) { throw cancelled }
catch (error: Exception) { onExternalPickerFinished(); failure = error.message ?: "No se pudo abrir el selector de CxC." }
                                    },
                                    enabled = !transferBusy && !reportAuxiliariesLoading,
                                    modifier = Modifier.fillMaxWidth(),
                                    shape = RoundedCornerShape(14.dp),
                                    border = androidx.compose.foundation.BorderStroke(1.dp, Green.copy(alpha = 0.72f)),
                                    colors = ButtonDefaults.outlinedButtonColors(contentColor = Green),
                                    contentPadding = PaddingValues(horizontal = 16.dp, vertical = 13.dp)
                                ) { Text("Exportar auxiliar de CxC (CSV)", fontWeight = FontWeight.Bold, maxLines = 2, softWrap = true, textAlign = androidx.compose.ui.text.style.TextAlign.Center) }
                                OutlinedButton(
                                    onClick = {
                                        onExternalPickerStarted()
                                        try { payablesCsvLauncher.launch("PrimordiaSyn-auxiliar-CxP-" + LocalDate.now() + ".csv") }
                                        catch (cancelled: kotlinx.coroutines.CancellationException) { throw cancelled }
catch (error: Exception) { onExternalPickerFinished(); failure = error.message ?: "No se pudo abrir el selector de CxP." }
                                    },
                                    enabled = !transferBusy && !reportAuxiliariesLoading,
                                    modifier = Modifier.fillMaxWidth(),
                                    shape = RoundedCornerShape(14.dp),
                                    border = androidx.compose.foundation.BorderStroke(1.dp, Green.copy(alpha = 0.72f)),
                                    colors = ButtonDefaults.outlinedButtonColors(contentColor = Green),
                                    contentPadding = PaddingValues(horizontal = 16.dp, vertical = 13.dp)
                                ) { Text("Exportar auxiliar de CxP (CSV)", fontWeight = FontWeight.Bold, maxLines = 2, softWrap = true, textAlign = androidx.compose.ui.text.style.TextAlign.Center) }
                            }
                        }
                    }
                    Section.EXPENSES -> {
                        item { ReportSectionHeader("Registrar y consultar gastos") }
                        item {
                            val activeExpenseTotal = expenses.sumOf { it.amountCents }
                            val voidedExpenseTotal = voidedExpenses.sumOf { it.amountCents }
                            Card(
                                modifier = Modifier.fillMaxWidth(),
                                shape = RoundedCornerShape(18.dp),
                                colors = CardDefaults.cardColors(containerColor = Color(0xFF0B1B35)),
                                border = androidx.compose.foundation.BorderStroke(1.dp, Gold.copy(alpha = 0.48f)),
                                elevation = CardDefaults.cardElevation(defaultElevation = 4.dp)
                            ) {
                                Column(
                                    modifier = Modifier.fillMaxWidth()
                                        .background(
                                            Brush.linearGradient(
                                                listOf(Color(0xFF3B2A24), Color(0xFF17243F), Color(0xFF101A35))
                                            )
                                        )
                                        .padding(15.dp),
                                    verticalArrangement = Arrangement.spacedBy(12.dp)
                                ) {
                                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(9.dp)) {
                                        Icon(Icons.Filled.ReceiptLong, contentDescription = null, tint = Gold, modifier = Modifier.size(21.dp))
                                        Text("Resumen de gastos registrados", color = Color.White, fontWeight = FontWeight.ExtraBold, fontSize = 14.sp)
                                    }
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                                    ) {
                                        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                            Text("Vigentes", color = Muted, fontSize = 11.sp, maxLines = 1)
                                            Text(money(activeExpenseTotal), color = Color.White, fontWeight = FontWeight.ExtraBold, fontSize = 16.sp, maxLines = 2)
                                            Text("${expenses.size} registros", color = Color(0xFF65E6B5), fontSize = 10.sp)
                                        }
                                        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                            Text("Anulados", color = Muted, fontSize = 11.sp, maxLines = 1)
                                            Text(money(voidedExpenseTotal), color = Color.White, fontWeight = FontWeight.Bold, fontSize = 16.sp, maxLines = 2)
                                            Text("${voidedExpenses.size} registros", color = Color(0xFFFFA08D), fontSize = 10.sp)
                                        }
                                    }
                                }
                            }
                        }
                        item {
                            ExpenseEditor(bankAccounts) { operationId, category, description, amount, method, note, transactionCurrencyCode, rateText, bankAccountId ->
                                withContext(Dispatchers.IO) {
                                    val now = LocalDateTime.now().toString()
                                    val originalAmount = Money.amountFromDecimal(amount, transactionCurrencyCode)
                                    val exchangeRate = if (transactionCurrencyCode == BusinessCurrency.code) null else {
                                        ExchangeRate.fromDecimal(
                                            transactionCurrencyCode, BusinessCurrency.code, rateText,
                                            now.take(10), "Tasa indicada al registrar el gasto"
                                        ).let { rate ->
                                            ExchangeRateEntity(
                                                id = "expense-exchange-rate:$operationId",
                                                sourceCurrency = rate.sourceCurrency,
                                                targetCurrency = rate.targetCurrency,
                                                rate = rate.rate.toPlainString(),
                                                effectiveAt = rate.effectiveAt,
                                                source = rate.source,
                                                createdAt = now
                                            )
                                        }
                                    }
                                    val baseAmount = if (exchangeRate == null) originalAmount else {
                                        Money.convert(originalAmount, exchangeRate.toDomain())
                                    }
                                    database.gestionProDao().recordExpense(
                                        ExpenseEntity(
                                            operationId, category, description, baseAmount.minorUnits,
                                            now, method, note, now
                                        ),
                                        bankAccountId,
                                        baseCurrencyCode = BusinessCurrency.code,
                                        transactionCurrencyCode = transactionCurrencyCode,
                                        exchangeRate = exchangeRate,
                                        originalAmountMinorUnits = originalAmount.minorUnits
                                    )
                                }
                                message = "Gasto registrado."
                                refresh++
                            }
                        }
                        item {
                            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                                Text("Historial de gastos del mes · ${expenses.size}", color = Color.White, fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f))
                                TextButton(onClick = { expenseHistoryExpanded = !expenseHistoryExpanded }) { Text(if (expenseHistoryExpanded) "Ocultar" else "Mostrar", color = Blue) }
                            }
                        }
                        if (expenseHistoryExpanded) {
                            if (expenses.isEmpty()) item { PanelCard("Sin gastos", "Registra aquí transporte, empaques, publicidad, servicios y otros costos operativos.") }
                            items(expenses, key = { it.id }) { expense ->
                            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                val currencyMetadata = expenseCurrencyMetadata[expense.id]
                                val originalAmountLabel = currencyMetadata?.let { metadata ->
                                    metadata.originalAmountMinorUnits?.let { minorUnits ->
                                        val amount = BigDecimal.valueOf(minorUnits, 2)
                                            .setScale(2, RoundingMode.HALF_UP).toPlainString()
                                        "${metadata.currencyCode} $amount"
                                    } ?: metadata.currencyCode
                                }
                                val exchangeRateLabel = currencyMetadata?.exchangeRateId
                                    ?.let(expenseExchangeRates::get)
                                    ?.let { rate -> "Tasa: 1 ${rate.sourceCurrency} = ${rate.rate} ${rate.targetCurrency}" }
                                val currencyDetail = if (currencyMetadata != null && currencyMetadata.currencyCode != currencyMetadata.baseCurrencyCode) {
                                    "\nOriginal: ${originalAmountLabel ?: currencyMetadata.currencyCode} · Base: ${(currencyMetadata.baseAmountCents?.let { money(it) } ?: "no disponible")}" +
                                        (exchangeRateLabel?.let { "\n$it" } ?: "")
                                } else ""
                                PanelCard(expense.description, "${expense.category} · ${money(expense.amountCents)}${currencyDetail}\n${expense.occurredAt.take(10)} · ${expense.paymentMethod}")
                                TextButton(
                                    colors = ButtonDefaults.textButtonColors(contentColor = Red),
                                    onClick = { expenseToVoid = expense; expenseVoidReason = "" }
                                ) { Text("Anular gasto", maxLines = 1, softWrap = false, overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis) }
                            }
                        }

                        }
                        item {
                            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                                Text("Gastos anulados del mes · ${voidedExpenses.size}", color = Color.White, fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f))
                                TextButton(onClick = { voidedExpenseHistoryExpanded = !voidedExpenseHistoryExpanded }) { Text(if (voidedExpenseHistoryExpanded) "Ocultar" else "Mostrar", color = Blue) }
                            }
                        }
                        if (voidedExpenseHistoryExpanded) {
                            if (voidedExpenses.isEmpty()) item { PanelCard("Sin anulaciones", "Los gastos anulados aparecerán aquí con su motivo.") }
                            items(voidedExpenses, key = { it.id }) { expense ->
                            val currencyMetadata = expenseCurrencyMetadata[expense.id]
                            val originalAmountLabel = currencyMetadata?.let { metadata ->
                                metadata.originalAmountMinorUnits?.let { minorUnits ->
                                    val amount = BigDecimal.valueOf(minorUnits, 2)
                                        .setScale(2, RoundingMode.HALF_UP).toPlainString()
                                    "${metadata.currencyCode} $amount"
                                } ?: metadata.currencyCode
                            }
                            val exchangeRateLabel = currencyMetadata?.exchangeRateId
                                ?.let(expenseExchangeRates::get)
                                ?.let { rate -> "Tasa: 1 ${rate.sourceCurrency} = ${rate.rate} ${rate.targetCurrency}" }
                            val currencyDetail = if (currencyMetadata != null && currencyMetadata.currencyCode != currencyMetadata.baseCurrencyCode) {
                                "\nOriginal: ${originalAmountLabel ?: currencyMetadata.currencyCode} · Base: ${(currencyMetadata.baseAmountCents?.let { money(it) } ?: "no disponible")}" +
                                    (exchangeRateLabel?.let { "\n$it" } ?: "")
                            } else ""
                            PanelCard(expense.description, "${expense.category} · ${money(expense.amountCents)}${currencyDetail}\nAnulado: ${expense.voidedAt?.take(10)} · Motivo: ${expense.voidReason}")
                        }
                        }
                    }
                }
                    item { Text("PrimordiaSyn · Gestión inteligente de negocios", color = Muted, fontSize = 12.sp, modifier = Modifier.padding(vertical = 22.dp)) }
                }
            }
        }
        val customerToEdit = editingCustomerId?.let { id -> customers.firstOrNull { it.id == id } }
        if (customerToEdit != null) {
            CustomerEditDialog(
                customer = customerToEdit,
                onDismiss = { editingCustomerId = null },
                onSave = { name, document, phone, address, openingBalance, openingBalanceDate ->
                    transferScope.launch {
                        try {
                            val openingCents = if (openingBalance.isBlank()) 0L else cents(openingBalance)
                            val openingDate = validateOpeningBalanceDate(openingCents, openingBalanceDate)
                            withContext(Dispatchers.IO) {
                                database.gestionProDao().updateCustomerWithOpeningBalance(
                                    customerToEdit.id, name, document.ifBlank { null }, phone, address,
                                    openingCents, openingDate
                                )
                            }
                            editingCustomerId = null
                            message = "Cliente actualizado."
                            refresh++
                        } catch (cancelled: kotlinx.coroutines.CancellationException) { throw cancelled }
catch (error: Exception) {
                            failure = if (error.message.orEmpty().contains("UNIQUE", true))
                                "El documento ya pertenece a otro cliente."
                            else error.message ?: "No se pudo actualizar."
                        }
                    }
                }
            )
        }
        val supplierToEdit = editingSupplierId?.let { id -> suppliers.firstOrNull { it.id == id } }
        if (supplierToEdit != null) {
            SupplierEditDialog(
                supplier = supplierToEdit,
                onDismiss = { editingSupplierId = null },
                onSave = { name, document, phone, address, openingBalance, openingBalanceDate ->
                    transferScope.launch {
                        try {
                            val openingCents = if (openingBalance.isBlank()) 0L else cents(openingBalance)
                            val openingDate = validateOpeningBalanceDate(openingCents, openingBalanceDate)
                            withContext(Dispatchers.IO) {
                                database.gestionProDao().updateSupplierWithOpeningBalance(
                                    supplierToEdit.id, name, document.ifBlank { null }, phone, address,
                                    openingCents, openingDate
                                )
                            }
                            editingSupplierId = null
                            message = "Proveedor actualizado."
                            refresh++
                        } catch (cancelled: kotlinx.coroutines.CancellationException) { throw cancelled }
catch (error: Exception) {
                            failure = if (error.message.orEmpty().contains("UNIQUE", true))
                                "El documento ya pertenece a otro proveedor."
                            else error.message ?: "No se pudo actualizar."
                        }
                    }
                }
            )
        }
        if (saleCancelTarget != null) {
            val saleToCancel = saleCancelTarget!!
            AlertDialog(
                shape = RoundedCornerShape(22.dp),
                containerColor = Color(0xFF101D3A),
                titleContentColor = Color.White,
                textContentColor = Color(0xFFC2D5EE),
                onDismissRequest = { saleCancelTarget = null },
                title = { Text("Confirmar anulación", maxLines = 2, softWrap = true, textAlign = androidx.compose.ui.text.style.TextAlign.Center) },
                text = { Text("Se restaurarán las existencias de esta venta. Solo se permite si no recibió pagos ni devoluciones.") },
                confirmButton = {
                    TextButton(
                        colors = ButtonDefaults.textButtonColors(contentColor = Red),onClick = {
                        transferScope.launch {
                            try {
                                withContext(Dispatchers.IO) { database.gestionProDao().cancelUnpaidSale(saleToCancel.id, LocalDateTime.now().toString()) }
                                saleCancelTarget = null
                                message = "Venta anulada e inventario restaurado."
                                refresh++
                            } catch (cancelled: kotlinx.coroutines.CancellationException) { throw cancelled }
catch (error: Exception) { failure = error.message ?: "No se pudo anular la venta."; saleCancelTarget = null }
                        }
                    }) { Text("Confirmar anulación", maxLines = 2, softWrap = true, textAlign = androidx.compose.ui.text.style.TextAlign.Center) }
                },
                dismissButton = { TextButton(onClick = { saleCancelTarget = null }) { Text("Volver") } }
            )
        }
        if (purchaseCancelTarget != null) {
            val purchaseToCancel = purchaseCancelTarget!!
            AlertDialog(
                shape = RoundedCornerShape(22.dp),
                containerColor = Color(0xFF101D3A),
                titleContentColor = Color.White,
                textContentColor = Color(0xFFC2D5EE),
                onDismissRequest = { purchaseCancelTarget = null },
                title = { Text("Confirmar anulación", maxLines = 2, softWrap = true, textAlign = androidx.compose.ui.text.style.TextAlign.Center) },
                text = { Text("Se descontarán las unidades compradas solo si todavía están disponibles. No se permite si la compra recibió pagos.") },
                confirmButton = {
                    TextButton(
                        colors = ButtonDefaults.textButtonColors(contentColor = Red),onClick = {
                        transferScope.launch {
                            try {
                                withContext(Dispatchers.IO) { database.gestionProDao().cancelUnpaidPurchase(purchaseToCancel.id, LocalDateTime.now().toString()) }
                                purchaseCancelTarget = null
                                message = "Compra anulada e inventario revertido."
                                refresh++
                            } catch (cancelled: kotlinx.coroutines.CancellationException) { throw cancelled }
catch (error: Exception) { failure = error.message ?: "No se pudo anular la compra."; purchaseCancelTarget = null }
                        }
                    }) { Text("Confirmar anulación", maxLines = 2, softWrap = true, textAlign = androidx.compose.ui.text.style.TextAlign.Center) }
                },
                dismissButton = { TextButton(onClick = { purchaseCancelTarget = null }) { Text("Volver") } }
            )
        }
        if (expenseToVoid != null) {
            val expenseTarget = expenseToVoid!!
            AlertDialog(
                shape = RoundedCornerShape(22.dp),
                containerColor = Color(0xFF101D3A),
                titleContentColor = Color.White,
                textContentColor = Color(0xFFC2D5EE),
                onDismissRequest = { expenseToVoid = null },
                title = { Text("Anular gasto", maxLines = 1, softWrap = false, overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis) },
                text = {
                    Column(Modifier.fillMaxWidth().heightIn(max = (LocalConfiguration.current.screenHeightDp * 0.42f).coerceIn(180f, 520f).dp).verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text("El gasto dejará de afectar los reportes, pero su registro y motivo se conservarán en el historial.")
                        OutlinedTextField(
                            value = expenseVoidReason,
                            onValueChange = { expenseVoidReason = it },
                            label = { Text("Motivo de anulación") },
                            minLines = 2,
                            modifier = Modifier.fillMaxWidth()
                        )
                    }
                },
                confirmButton = {
                    TextButton(
                        colors = ButtonDefaults.textButtonColors(contentColor = Red),
                        enabled = expenseVoidReason.trim().length >= 3,
                        onClick = {
                            transferScope.launch {
                                try {
                                    withContext(Dispatchers.IO) {
                                        database.gestionProDao().voidExpense(expenseTarget.id, expenseVoidReason, LocalDateTime.now().toString())
                                    }
                                    expenseToVoid = null
                                    message = "Gasto anulado; el movimiento quedó en el historial."
                                    refresh++
                                } catch (cancelled: kotlinx.coroutines.CancellationException) { throw cancelled }
catch (error: Exception) {
                                    failure = error.message ?: "No se pudo anular el gasto."
                                    expenseToVoid = null
                                }
                            }
                        }
                    ) { Text("Confirmar anulación", maxLines = 2, softWrap = true, textAlign = androidx.compose.ui.text.style.TextAlign.Center) }
                },
                dismissButton = { TextButton(onClick = { expenseToVoid = null }) { Text("Volver") } }
            )
        }
        val productToEdit = editingProductId?.let { id -> products.firstOrNull { it.id == id } }
        if (productToEdit != null) {
            ProductEditDialog(
                product = productToEdit,
                onDismiss = { editingProductId = null },
                onSave = { sku, name, description, cost, price, leadTimeDays, safetyStockDays ->
                    transferScope.launch {
                        try {
                            withContext(Dispatchers.IO) {
                                database.gestionProDao().updateProductDetails(
                                    productToEdit.id, sku, name, description,
                                    cents(cost), cents(price), leadTimeDays.toInt(),
                                    safetyStockDays.toInt(), LocalDateTime.now().toString()
                                )
                            }
                            editingProductId = null
                            message = "Producto actualizado. La existencia se modifica desde Ajuste de inventario."
                            refresh++
                        } catch (cancelled: kotlinx.coroutines.CancellationException) { throw cancelled }
catch (error: Exception) {
                            failure = if (error.message.orEmpty().contains("UNIQUE", true))
                                "El SKU ya pertenece a otro producto."
                            else error.message ?: "No se pudo actualizar el producto."
                        }
                    }
                }
            )
        }
        if (showBackupPasswordDialog) {
            AlertDialog(
                shape = RoundedCornerShape(22.dp),
                containerColor = Color(0xFF101D3A),
                titleContentColor = Color.White,
                textContentColor = Color(0xFFC2D5EE),
                onDismissRequest = { showBackupPasswordDialog = false; backupPassword = ""; backupPasswordConfirm = "" },
                title = { Text("Proteger copia de seguridad", maxLines = 2, softWrap = true, overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis) },
                text = {
                    Column(
                        Modifier.fillMaxWidth().heightIn(max = (LocalConfiguration.current.screenHeightDp * 0.42f).coerceIn(180f, 520f).dp).verticalScroll(rememberScrollState()),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Text("Crea un PIN alfanumérico de exactamente 6 caracteres. Puedes combinar letras y números, sin espacios ni símbolos. Las copias antiguas seguirán aceptando la contraseña original con la que fueron creadas. Guarda el PIN en un lugar seguro: no se puede recuperar si lo pierdes.")
                        OutlinedTextField(
                            value = backupPassword,
                            onValueChange = { backupPassword = it.filter { ch -> ch in 'a'..'z' || ch in 'A'..'Z' || ch in '0'..'9' }.take(6) },
                            label = { Text("PIN del respaldo (6 caracteres)") },
                            modifier = Modifier.fillMaxWidth(),
                            singleLine = true,
                            visualTransformation = PasswordVisualTransformation(),
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password)
                        )
                        OutlinedTextField(
                            value = backupPasswordConfirm,
                            onValueChange = { backupPasswordConfirm = it.filter { ch -> ch in 'a'..'z' || ch in 'A'..'Z' || ch in '0'..'9' }.take(6) },
                            label = { Text("Confirmar contraseña") },
                            modifier = Modifier.fillMaxWidth(),
                            singleLine = true,
                            visualTransformation = PasswordVisualTransformation(),
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password)
                        )
                        if (backupPassword.isNotEmpty() && backupPassword.length != 6) Text("El PIN debe tener exactamente 6 caracteres.", color = Red, fontSize = 12.sp)
                        if (backupPasswordConfirm.isNotEmpty() && backupPassword != backupPasswordConfirm) Text("Las contraseñas no coinciden.", color = Red, fontSize = 12.sp)
                    }
                },
                confirmButton = {
                    TextButton(
                        enabled = backupPassword.length == 6 && backupPasswordConfirm.length == 6 && backupPassword == backupPasswordConfirm,
                        onClick = {
                            pendingTransferPassword = backupPassword
                            backupPassword = ""
                            backupPasswordConfirm = ""
                            showBackupPasswordDialog = false
                            onExternalPickerStarted()
                            try { backupLauncher.launch("PrimordiaSyn-respaldo-cifrado-" + LocalDate.now() + ".gpb") } catch (cancelled: kotlinx.coroutines.CancellationException) { throw cancelled }
catch (error: Exception) { onExternalPickerFinished(); pendingTransferPassword = ""; failure = error.message ?: "No se pudo abrir el selector para guardar el respaldo." }
                        }
                    ) { Text("Continuar") }
                },
                dismissButton = { TextButton(onClick = { showBackupPasswordDialog = false; backupPassword = ""; backupPasswordConfirm = "" }) { Text("Cancelar") } }
            )
        }
        if (showRestorePasswordDialog) {
            AlertDialog(
                shape = RoundedCornerShape(22.dp),
                containerColor = Color(0xFF101D3A),
                titleContentColor = Color.White,
                textContentColor = Color(0xFFC2D5EE),
                onDismissRequest = { showRestorePasswordDialog = false; restorePassword = "" },
                title = { Text("Restaurar copia cifrada", maxLines = 2, softWrap = true, overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis) },
                text = {
                    Column(
                        Modifier.fillMaxWidth().heightIn(max = (LocalConfiguration.current.screenHeightDp * 0.42f).coerceIn(180f, 520f).dp).verticalScroll(rememberScrollState()),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Text("Selecciona el respaldo. Si es un respaldo antiguo de archivo SQLite, deja la contraseña vacía. Si fue creado con cifrado, escribe su contraseña original; los respaldos nuevos usan un PIN de 6 caracteres. Los datos actuales solo se reemplazarán después de verificar el archivo.")
                        OutlinedTextField(
                            value = restorePassword,
                            onValueChange = { restorePassword = it.take(64) },
                            label = { Text("Contraseña del respaldo") },
                            modifier = Modifier.fillMaxWidth(),
                            singleLine = true,
                            visualTransformation = PasswordVisualTransformation(),
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password)
                        )
                    }
                },
                confirmButton = {
                    TextButton(
                        enabled = restorePassword.isEmpty() || restorePassword.length in 6..64,
                        onClick = {
                            pendingTransferPassword = restorePassword
                            restorePassword = ""
                            showRestorePasswordDialog = false
                            onExternalPickerStarted()
                            try { restoreLauncher.launch(arrayOf("*/*")) } catch (cancelled: kotlinx.coroutines.CancellationException) { throw cancelled }
catch (error: Exception) { onExternalPickerFinished(); pendingTransferPassword = ""; failure = error.message ?: "No se pudo abrir el explorador de archivos para restaurar el respaldo." }
                        }
                    ) { Text("Seleccionar archivo", maxLines = 2, softWrap = true, textAlign = androidx.compose.ui.text.style.TextAlign.Center) }
                },
                dismissButton = { TextButton(onClick = { showRestorePasswordDialog = false; restorePassword = "" }) { Text("Cancelar") } }
            )
        }
        if (transferBusy) {
            AlertDialog(
                shape = RoundedCornerShape(22.dp),
                containerColor = Color(0xFF101D3A),
                titleContentColor = Color.White,
                textContentColor = Color(0xFFC2D5EE),
                onDismissRequest = { },
                title = { Text("Procesando respaldo", maxLines = 1, softWrap = false, overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis) },
                text = {
                    Row(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
                        CircularProgressIndicator()
                        Text("No cierres la aplicación ni registres operaciones hasta que termine el proceso.")
                    }
                },
                confirmButton = { }
            )
        }
    }
}
}

@Composable
private fun SaleReturnHistoryInline(saleId: String, dao: GestionProDao) {
    var returns by remember(saleId) { mutableStateOf(emptyList<SaleReturnEntity>()) }
    LaunchedEffect(saleId) {
        returns = withContext(Dispatchers.IO) { dao.saleReturnsForSale(saleId) }
    }
    if (returns.isNotEmpty()) {
        Text("Devoluciones registradas", color = Muted, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
        returns.forEach { item ->
            PanelCard(
                "Devolución · ${item.createdAt.take(10)}",
                money(item.amountCents) + " · " +
                    (if (item.settlement == "credit") "Crédito aplicado" else "Reembolso realizado") +
                    "\nMotivo: " + item.reason
            )
        }
    }
}

@Composable
private fun PurchaseLineHistoryInline(purchaseId: String, dao: GestionProDao) {
    var lines by remember(purchaseId) {
        mutableStateOf(emptyList<Pair<PurchaseLineEntity, Long?>>())
    }
    LaunchedEffect(purchaseId) {
        lines = withContext(Dispatchers.IO) {
            dao.purchaseLinesForPurchase(purchaseId).map { line ->
                line to dao.findProduct(line.productId)?.stockMilliUnits
            }
        }
    }
    if (lines.isNotEmpty()) {
        Text("Artículos recibidos en esta compra", color = Muted, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
        lines.forEach { (line, currentStock) ->
            PanelCard(
                line.description,
                quantity(line.quantityMilliUnits) + " × " + money(line.unitCostCents) +
                    " = " + money(line.lineTotalCents) +
                    "\nExistencia actual: " + (currentStock?.let { quantity(it) } ?: "producto no disponible")
            )
        }
    }
}

@Composable
private fun PurchaseReturnHistoryInline(purchaseId: String, dao: GestionProDao) {
    var returns by remember(purchaseId) { mutableStateOf(emptyList<PurchaseReturnEntity>()) }
    var expanded by rememberSaveable(purchaseId) { mutableStateOf(false) }
    LaunchedEffect(purchaseId) {
        returns = withContext(Dispatchers.IO) { dao.purchaseReturnsForPurchase(purchaseId) }
    }
    if (returns.isNotEmpty()) {
        Row(
            Modifier.fillMaxWidth().clickable { expanded = !expanded },
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text("Devoluciones al proveedor (${returns.size})", color = Muted, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
            Text(if (expanded) "Ocultar" else "Ver historial", color = Blue, fontSize = 12.sp, fontWeight = FontWeight.Bold)
        }
        if (expanded) returns.forEach { item ->
            PanelCard(
                "Devolución · ${item.createdAt.take(10)}",
                money(item.amountCents) + " · " +
                    (if (item.settlement == "credit") "Crédito aplicado" else "Reembolso recibido") +
                    "\nMotivo: " + item.reason
            )
        }
    }
}

@Composable
private fun SaleReceivableHistoryCard(sale: SaleEntity, customerName: String, dao: GestionProDao, refreshKey: Int) {
    var payments by remember(sale.id) { mutableStateOf(emptyList<PaymentEntity>()) }
    var returns by remember(sale.id) { mutableStateOf(emptyList<SaleReturnEntity>()) }
    var paymentsExpanded by rememberSaveable(sale.id) { mutableStateOf(false) }
    var returnsExpanded by rememberSaveable(sale.id) { mutableStateOf(false) }
    LaunchedEffect(sale.id, refreshKey) {
        val history = withContext(Dispatchers.IO) {
            dao.paymentHistoryForSale(sale.id) to dao.saleReturnsForSale(sale.id)
        }
        payments = history.first
        returns = history.second
    }
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        PanelCard(
            "Venta " + sale.id.take(8) + " · " + customerName,
            "Total: " + money(sale.totalCents) + " · Pagado: " + money(sale.paidCents) +
                "\nSaldo: " + money(sale.balanceCents) + " · Vence: " + (sale.dueAt?.take(10) ?: "Sin fecha")
        )
        if (payments.isNotEmpty()) {
            Row(
                Modifier.fillMaxWidth().clickable { paymentsExpanded = !paymentsExpanded },
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text("Abonos y reversiones (${payments.size})", color = Muted, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
                Text(if (paymentsExpanded) "Ocultar" else "Ver historial", color = Blue, fontSize = 12.sp, fontWeight = FontWeight.Bold)
            }
            if (paymentsExpanded) payments.forEach { payment ->
                PanelCard(
                    (if (payment.amountCents < 0L) "Reversión de abono · " else "Abono · ") + payment.paidAt.take(10),
                    money(kotlin.math.abs(payment.amountCents)) + " · " + payment.note.ifBlank { "Sin nota adicional" }
                )
            }
        }
        if (returns.isNotEmpty()) {
            Row(
                Modifier.fillMaxWidth().clickable { returnsExpanded = !returnsExpanded },
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text("Devoluciones registradas (${returns.size})", color = Muted, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
                Text(if (returnsExpanded) "Ocultar" else "Ver historial", color = Blue, fontSize = 12.sp, fontWeight = FontWeight.Bold)
            }
            if (returnsExpanded) returns.forEach { item ->
                PanelCard(
                    "Devolución · ${item.createdAt.take(10)}",
                    money(item.amountCents) + " · " +
                        (if (item.settlement == "credit") "Crédito aplicado" else "Reembolso realizado") +
                        "\nMotivo: " + item.reason
                )
            }
        }
    }
}

@Composable
private fun SupplierPayableHistoryCard(purchase: PurchaseEntity, supplierName: String, dao: GestionProDao, refreshKey: Int) {
    var payments by remember(purchase.id) { mutableStateOf(emptyList<SupplierPaymentEntity>()) }
    var returns by remember(purchase.id) { mutableStateOf(emptyList<PurchaseReturnEntity>()) }
    var paymentsExpanded by rememberSaveable(purchase.id) { mutableStateOf(false) }
    var returnsExpanded by rememberSaveable(purchase.id) { mutableStateOf(false) }
    LaunchedEffect(purchase.id, refreshKey) {
        val history = withContext(Dispatchers.IO) {
            dao.supplierPaymentsForPurchase(purchase.id) to dao.purchaseReturnsForPurchase(purchase.id)
        }
        payments = history.first
        returns = history.second
    }
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        PanelCard(
            "Compra " + purchase.id.take(8) + " · " + supplierName,
            "Total: " + money(purchase.totalCents) + " · Pagado: " + money(purchase.paidCents) +
                "\nSaldo: " + money(purchase.balanceCents) + " · Vence: " + (purchase.dueAt?.take(10) ?: "Sin fecha")
        )
        if (payments.isNotEmpty()) {
            Row(
                Modifier.fillMaxWidth().clickable { paymentsExpanded = !paymentsExpanded },
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text("Pagos y reversiones (${payments.size})", color = Muted, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
                Text(if (paymentsExpanded) "Ocultar" else "Ver historial", color = Blue, fontSize = 12.sp, fontWeight = FontWeight.Bold)
            }
            if (paymentsExpanded) payments.forEach { payment ->
                PanelCard(
                    "Pago · ${payment.paidAt.take(10)}",
                    money(payment.amountCents) + " · " + payment.note.ifBlank { "Sin nota adicional" }
                )
            }
        }
        if (returns.isNotEmpty()) {
            Row(
                Modifier.fillMaxWidth().clickable { returnsExpanded = !returnsExpanded },
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text("Devoluciones al proveedor (${returns.size})", color = Muted, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
                Text(if (returnsExpanded) "Ocultar" else "Ver historial", color = Blue, fontSize = 12.sp, fontWeight = FontWeight.Bold)
            }
            if (returnsExpanded) returns.forEach { item ->
                PanelCard(
                    "Devolución · ${item.createdAt.take(10)}",
                    money(item.amountCents) + " · " +
                        (if (item.settlement == "credit") "Crédito aplicado" else "Reembolso recibido") +
                        "\nMotivo: " + item.reason
                )
            }
        }
    }
}

@Composable
private fun AccountStatementPanel(
    title: String,
    dao: GestionProDao,
    refreshKey: Int,
    customerId: String? = null,
    supplierId: String? = null,
    onChanged: () -> Unit
) {
    var rows by remember(title, customerId, supplierId) { mutableStateOf(emptyList<AccountStatementPageRow>()) }
    var statementPageIndex by rememberSaveable(title, customerId, supplierId) { mutableIntStateOf(0) }
    var reversedPaymentIds by remember(title, customerId, supplierId) { mutableStateOf(emptySet<String>()) }
    var totalRows by remember(title, customerId, supplierId) { mutableIntStateOf(0) }
    var totalDebits by remember(title, customerId, supplierId) { mutableLongStateOf(0L) }
    var totalCredits by remember(title, customerId, supplierId) { mutableLongStateOf(0L) }
    var openingAdjustments by remember(title, customerId, supplierId) { mutableStateOf(emptyList<OpeningBalanceAdjustmentEntity>()) }
    var loading by remember(title, customerId, supplierId) { mutableStateOf(true) }
    var loadError by remember(title, customerId, supplierId) { mutableStateOf<String?>(null) }
    var pendingReversal by remember { mutableStateOf<AccountStatementRow?>(null) }
    var reversalReason by rememberSaveable(title, customerId, supplierId) { mutableStateOf("") }
    var reversalError by remember { mutableStateOf<String?>(null) }
    var reversing by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    LaunchedEffect(customerId, supplierId, refreshKey) { statementPageIndex = 0 }
    LaunchedEffect(customerId, supplierId, refreshKey, statementPageIndex) {
        loading = true
        loadError = null
        try {
            val result = withContext(Dispatchers.IO) {
                if (customerId != null) {
                    val page = dao.customerAccountStatementPage(customerId, LEDGER_PAGE_SIZE, statementPageIndex * LEDGER_PAGE_SIZE)
                    val reversed = dao.customerReversedPaymentIds(customerId).toSet()
                    Triple(page, reversed, page.firstOrNull())
                } else if (supplierId != null) {
                    val page = dao.supplierAccountStatementPage(supplierId, LEDGER_PAGE_SIZE, statementPageIndex * LEDGER_PAGE_SIZE)
                    val reversed = dao.supplierReversedPaymentIds(supplierId).toSet()
                    Triple(page, reversed, page.firstOrNull())
                } else Triple(emptyList<AccountStatementPageRow>(), emptySet(), null)
            }
            rows = result.first
            reversedPaymentIds = result.second
            totalRows = result.third?.totalRows ?: 0
            totalDebits = result.third?.totalDebitsCents ?: 0L
            totalCredits = result.third?.totalCreditsCents ?: 0L
            openingAdjustments = withContext(Dispatchers.IO) {
                when {
                    customerId != null -> dao.openingBalanceAdjustmentHistory("CUSTOMER", customerId)
                    supplierId != null -> dao.openingBalanceAdjustmentHistory("SUPPLIER", supplierId)
                    else -> emptyList()
                }
            }
        } catch (cancelled: kotlinx.coroutines.CancellationException) { throw cancelled }
catch (error: Exception) {
            loadError = error.message ?: "No se pudo cargar el estado de cuenta."
        } finally {
            loading = false
        }
    }
    val finalBalance = totalDebits - totalCredits
    Column(verticalArrangement = Arrangement.spacedBy(5.dp)) {
        PanelCard(
            "Estado de cuenta · " + title,
            "Cargos: " + money(totalDebits) + "\nAbonos y créditos: " + money(totalCredits) +
                "\nSaldo acumulado: " + money(finalBalance) +
                "\nLos saldos iniciales y sus abonos se muestran por separado de las facturas."
        )

        if (openingAdjustments.isNotEmpty()) {
            PanelCard(
                "Trazabilidad del saldo inicial",
                openingAdjustments.joinToString("\n\n") { adjustment ->
                    adjustment.changedAt.replace('T', ' ') +
                        "\nAnterior: " + money(adjustment.previousAmountCents) +
                        " · Nuevo: " + money(adjustment.newAmountCents) +
                        "\nFecha anterior: " + (adjustment.previousBusinessDate ?: "Sin fecha") +
                        " · Fecha nueva: " + (adjustment.newBusinessDate ?: "Sin fecha") +
                        "\nMotivo: " + adjustment.reason
                }
            )
        }
        when {
            loading -> PanelCard("Cargando historial", "Consultando los movimientos de la cuenta…")
            loadError != null -> PanelCard("No se pudo cargar", loadError!!)
            rows.isEmpty() -> PanelCard("Sin movimientos", "Todavía no hay ventas/compras, abonos/pagos ni devoluciones a crédito para esta cuenta.")
            else -> {
                HistoryPaginationBar(
                    pageIndex = statementPageIndex,
                    total = totalRows,
                    pageSize = LEDGER_PAGE_SIZE,
                    onPrevious = { statementPageIndex = (statementPageIndex - 1).coerceAtLeast(0) },
                    onNext = { statementPageIndex++ }
                )
                rows.forEach { row ->
                    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        PanelCard(
                            row.operationType + " · " + row.occurredAt.replace('T', ' '),
                            (row.description.ifBlank { row.referenceId }) +
                                "\nDebe: " + money(row.debitCents) + " · Haber: " + money(row.creditCents) +
                                "\nSaldo: " + money(row.balanceAfterCents)
                        )
                        if ((row.operationType == "Abono saldo inicial" || row.operationType == "Abono" ||
                                (supplierId != null && row.operationType == "Pago")) &&
                            !reversedPaymentIds.contains(row.referenceId)) {
                            TextButton(onClick = {
                                pendingReversal = AccountStatementRow(row.occurredAt, row.operationType, row.referenceId, row.description, row.debitCents, row.creditCents)
                                reversalReason = ""
                                reversalError = null
                            }) { Text("Revertir abono / pago", color = Red, fontWeight = FontWeight.SemiBold, maxLines = 2, softWrap = true, textAlign = androidx.compose.ui.text.style.TextAlign.Center) }
                        }
                    }
                }
            }
        }
    }
    pendingReversal?.let { row ->
        AlertDialog(
            shape = RoundedCornerShape(22.dp),
            containerColor = Color(0xFF101D3A),
            titleContentColor = Color.White,
            textContentColor = Color(0xFFC2D5EE),
            onDismissRequest = { if (!reversing) pendingReversal = null },
            title = { Text("Confirmar reversión", maxLines = 1, softWrap = false, overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis) },
            text = {
                Column(Modifier.fillMaxWidth().heightIn(max = (LocalConfiguration.current.screenHeightDp * 0.42f).coerceIn(180f, 520f).dp).verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("Se registrará un movimiento compensatorio de ${money(row.creditCents)}. El original permanecerá en el historial y se restaurará el saldo pendiente.")
                    Text("El movimiento también corregirá la caja o el banco según el método del pago original.", color = Muted)
                    OutlinedTextField(
                        value = reversalReason,
                        onValueChange = { reversalReason = it },
                        label = { Text("Motivo obligatorio") },
                        modifier = Modifier.fillMaxWidth(),
                        enabled = !reversing
                    )
                    reversalError?.let { Text(it, color = Red, fontSize = 12.sp) }
                }
            },
            confirmButton = {
                TextButton(
                    enabled = reversalReason.isNotBlank() && !reversing,
                    colors = ButtonDefaults.textButtonColors(contentColor = Red),
                    onClick = {
                        reversing = true
                        reversalError = null
                        scope.launch {
                            try {
                                withContext(Dispatchers.IO) {
                                    if (customerId != null && row.operationType == "Abono") {
                                        dao.reverseSalePayment(
                                            row.referenceId, LocalDateTime.now().toString(), reversalReason
                                        )
                                    } else if (customerId != null) {
                                        dao.reverseCustomerOpeningBalancePayment(
                                            row.referenceId, LocalDateTime.now().toString(), reversalReason
                                        )
                                    } else if (supplierId != null && row.operationType == "Pago") {
                                        dao.reverseSupplierPayment(
                                            row.referenceId, LocalDateTime.now().toString(), reversalReason
                                        )
                                    } else if (supplierId != null) {
                                        dao.reverseSupplierOpeningBalancePayment(
                                            row.referenceId, LocalDateTime.now().toString(), reversalReason
                                        )
                                    } else error("No se identificó la cuenta que se va a corregir.")
                                }
                                pendingReversal = null
                                reversalReason = ""
                                onChanged()
                            } catch (failure: CancellationException) {
                                throw failure
                            } catch (cancelled: kotlinx.coroutines.CancellationException) { throw cancelled }
catch (failure: Exception) {
                                reversalError = failure.message ?: "No se pudo registrar la reversión."
                            } finally {
                                reversing = false
                            }
                        }
                    }
                ) { Text(if (reversing) "Revirtiendo…" else "Confirmar reversión") }
            },
            dismissButton = {
                TextButton(enabled = !reversing, onClick = { pendingReversal = null }, colors = ButtonDefaults.textButtonColors(contentColor = Blue)) { Text("Cancelar") }
            }
        )
    }
}

@Composable
private fun NavItem(label: String, selected: Boolean, modifier: Modifier, click: () -> Unit) {
    val accent = if (selected) Blue else Color(0xFF5579A8)
    Surface(
        onClick = click,
        modifier = modifier.heightIn(min = 48.dp),
        shape = RoundedCornerShape(13.dp),
        color = Color.Transparent,
        border = androidx.compose.foundation.BorderStroke(
            width = if (selected) 1.5.dp else 1.dp,
            color = accent.copy(alpha = if (selected) 0.96f else 0.38f)
        ),
        shadowElevation = if (selected) 7.dp else 1.dp
    ) {
        Box(
            Modifier.fillMaxWidth()
                .background(
                    androidx.compose.ui.graphics.Brush.linearGradient(
                        if (selected) listOf(Blue.copy(alpha = 0.34f), Color(0xFF12375A), Color(0xFF171B43))
                        else listOf(Color(0xFF102849), Color(0xFF0A1730))
                    )
                )
                .padding(horizontal = 9.dp, vertical = 11.dp),
            contentAlignment = Alignment.Center
        ) {
            Text(
                label,
                color = if (selected) Color.White else Color(0xFFB9C9E8),
                fontSize = 12.sp,
                fontWeight = if (selected) FontWeight.ExtraBold else FontWeight.SemiBold,
                maxLines = 1,
                softWrap = false,
                overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis
            )
        }
    }
}

private data class SaleReturnOption(
    val line: SaleLineEntity,
    val returnedQuantityMilliUnits: Long,
    val returnedAmountCents: Long,
    val netLineAmountCents: Long
)

private data class SaleReturnDraftLine(
    val line: SaleLineEntity,
    val quantityMilliUnits: Long,
    val amountCents: Long,
    val condition: String
)

@Composable
private fun SaleReturnEditor(
    sales: List<SaleEntity>,
    bankAccounts: List<BankAccountEntity>,
    loadLines: suspend (String) -> List<SaleReturnOption>,
    loadReturns: suspend (String) -> List<SaleReturnEntity>,
    completeRefund: suspend (String, String, String?) -> Unit,
    save: suspend (String, String, SaleEntity, List<SaleReturnDraftLine>, String, String, String) -> Unit
) {
    var saleId by rememberSaveable { mutableStateOf("") }
    var operationId by rememberSaveable { mutableStateOf(UUID.randomUUID().toString()) }
    var operationCreatedAt by rememberSaveable { mutableStateOf(LocalDateTime.now().toString()) }
    var initializedSaleId by rememberSaveable { mutableStateOf("") }
    var options by remember { mutableStateOf(emptyList<SaleReturnOption>()) }
    var history by remember { mutableStateOf(emptyList<SaleReturnEntity>()) }
    var selectedLineId by rememberSaveable { mutableStateOf("") }
    var qty by rememberSaveable { mutableStateOf("1") }
    var reason by rememberSaveable { mutableStateOf("") }
    var settlement by rememberSaveable { mutableStateOf("credit") }
    var refundPaymentMethod by rememberSaveable { mutableStateOf("Efectivo") }
    var refundMethodExpanded by remember { mutableStateOf(false) }
    var selectedRefundBankAccountId by rememberSaveable { mutableStateOf("") }
    var refundBankExpanded by remember { mutableStateOf(false) }
    var condition by rememberSaveable { mutableStateOf("restock") }
    var drafts by rememberSaveable(
        stateSaver = listSaver<List<SaleReturnDraftLine>, String>(
            save = { lines -> lines.flatMap { draft ->
                listOf(
                    draft.line.id, draft.line.saleId, draft.line.productId, draft.line.description,
                    draft.line.quantityMilliUnits.toString(), draft.line.unitPriceCents.toString(),
                    draft.line.lineTotalCents.toString(), draft.line.unitCostCents.toString(),
                    draft.line.costSnapshotKnown.toString(), draft.quantityMilliUnits.toString(),
                    draft.amountCents.toString(), draft.condition
                )
            } },
            restore = { saved -> saved.chunked(12).mapNotNull { v ->
                if (v.size != 12) return@mapNotNull null
                val numbers = v.slice(4..7).map { it.toLongOrNull() ?: return@mapNotNull null }
                val known = v[8].toBooleanStrictOrNull() ?: return@mapNotNull null
                val draftQty = v[9].toLongOrNull() ?: return@mapNotNull null
                val amount = v[10].toLongOrNull() ?: return@mapNotNull null
                SaleReturnDraftLine(
                    SaleLineEntity(v[0], v[1], v[2], v[3], numbers[0], numbers[1], numbers[2], numbers[3], known),
                    draftQty, amount, v[11]
                )
            } }
        )
    ) { mutableStateOf(emptyList()) }
    var saleExpanded by remember { mutableStateOf(false) }
    var lineExpanded by remember { mutableStateOf(false) }
    var busy by remember { mutableStateOf(false) }
    var servicePriceDrafts by remember { mutableStateOf(emptyMap<String, String>()) }
    var error by remember { mutableStateOf<String?>(null) }
    val scope = rememberCoroutineScope()
    val sale = sales.firstOrNull { it.id == saleId }
    val selected = options.firstOrNull { it.line.id == selectedLineId }
    val selectedAlreadyDrafted = drafts.any { it.line.id == selectedLineId }

    LaunchedEffect(saleId, sales) {
        if (saleId.isBlank()) {
            options = emptyList()
            history = emptyList()
        } else {
            options = loadLines(saleId)
            history = loadReturns(saleId)
        }
        if (initializedSaleId != saleId) {
            initializedSaleId = saleId
            operationId = UUID.randomUUID().toString()
            operationCreatedAt = LocalDateTime.now().toString()
            selectedLineId = ""
            drafts = emptyList()
            qty = "1"
            reason = ""
            condition = "restock"
            settlement = if ((sale?.balanceCents ?: 0L) > 0L) "credit" else "refund"
            refundPaymentMethod = "Efectivo"
        }
    }

    EditorCard("Registrar devolución") {
        Box {
            OutlinedButton(
                onClick = { saleExpanded = true },
                modifier = Modifier.fillMaxWidth(),
                enabled = sales.isNotEmpty(),
                shape = RoundedCornerShape(14.dp),
                colors = ButtonDefaults.outlinedButtonColors(contentColor = Blue)
            ) {
                if (sale == null) Text("Seleccionar venta", textAlign = androidx.compose.ui.text.style.TextAlign.Center)
                else Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text("Venta ${sale.id.take(8)}", textAlign = androidx.compose.ui.text.style.TextAlign.Center)
                    Text("Total: ${money(sale.totalCents)}", textAlign = androidx.compose.ui.text.style.TextAlign.Center)
                    Text("Saldo pendiente: ${money(sale.balanceCents)}", color = Blue, fontWeight = FontWeight.Bold, textAlign = androidx.compose.ui.text.style.TextAlign.Center)
                }
            }
            DropdownMenu(expanded = saleExpanded, onDismissRequest = { saleExpanded = false }) {
                sales.filter { it.status != "cancelled" && it.totalCents > 0L }.forEach { item ->
                    DropdownMenuItem(
                        text = { Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                            Text("Venta ${item.id.take(8)}")
                            Text("Total: ${money(item.totalCents)}")
                            Text("Saldo pendiente: ${money(item.balanceCents)}", color = Blue, fontWeight = FontWeight.Bold)
                        } },
                        onClick = { saleId = item.id; saleExpanded = false }
                    )
                }
            }
        }

        Box {
            OutlinedButton(
                onClick = { lineExpanded = true },
                modifier = Modifier.fillMaxWidth(),
                enabled = options.any { option -> option.line.quantityMilliUnits > option.returnedQuantityMilliUnits && drafts.none { it.line.id == option.line.id } },
                shape = RoundedCornerShape(14.dp),
                colors = ButtonDefaults.outlinedButtonColors(contentColor = Blue)
            ) {
                Text(selected?.line?.description ?: "Agregar artículo vendido", maxLines = 2, softWrap = true, textAlign = androidx.compose.ui.text.style.TextAlign.Center, overflow = TextOverflow.Ellipsis)
            }
            DropdownMenu(expanded = lineExpanded, onDismissRequest = { lineExpanded = false }) {
                options.filter { option ->
                    option.line.quantityMilliUnits > option.returnedQuantityMilliUnits &&
                        drafts.none { it.line.id == option.line.id }
                }.forEach { option ->
                    val line = option.line
                    val returned = option.returnedQuantityMilliUnits
                    DropdownMenuItem(
                        text = {
                            Text("${line.description}\nDisponible: ${quantity(line.quantityMilliUnits - returned)}", maxLines = 2, softWrap = true, textAlign = androidx.compose.ui.text.style.TextAlign.Center, overflow = TextOverflow.Ellipsis)
                        },
                        onClick = { selectedLineId = line.id; lineExpanded = false; qty = "1" }
                    )
                }
            }
        }
        if (selected != null) {
            val available = selected.line.quantityMilliUnits - selected.returnedQuantityMilliUnits
            Text("Cantidad todavía disponible: ${quantity(available)}", color = Muted, fontSize = 12.sp)
        }
        Field("Cantidad de este artículo", qty, { qty = it }, KeyboardType.Decimal)
        FlowRow(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            FilterChip(selected = condition == "restock", onClick = { condition = "restock" }, label = { Text("Reintegrar stock", maxLines = 1, softWrap = false, overflow = TextOverflow.Ellipsis) })
            FilterChip(selected = condition == "damaged", onClick = { condition = "damaged" }, label = { Text("Dañado") })
        }
        Button(
            enabled = selected != null && !selectedAlreadyDrafted && !busy,
            onClick = {
                try {
                    val quantity = milli(qty)
                    require(quantity > 0L) { "La cantidad debe ser positiva." }
                    val available = selected!!.line.quantityMilliUnits - selected.returnedQuantityMilliUnits
                    require(quantity <= available) { "La cantidad supera lo que queda disponible para devolver." }
                    val cumulativeQuantity = Math.addExact(selected.returnedQuantityMilliUnits, quantity)
                    val cumulativeAmount = com.gestiopro.app.domain.calculateProportionalAmountCents(
                        selected.netLineAmountCents, selected.line.quantityMilliUnits, cumulativeQuantity
                    )
                    val amount = Math.subtractExact(cumulativeAmount, selected.returnedAmountCents)
                    require(amount > 0L) { "El importe calculado debe ser mayor que cero." }
                    drafts = drafts + SaleReturnDraftLine(selected.line, quantity, amount, condition)
                    selectedLineId = ""
                    qty = "1"
                    error = null
                } catch (cancelled: kotlinx.coroutines.CancellationException) { throw cancelled }
catch (e: Exception) {
                    error = e.message ?: "No se pudo agregar el artículo."
                }
            },
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(14.dp),
            colors = ButtonDefaults.buttonColors(containerColor = Blue, contentColor = Navy)
        ) { Text("Agregar artículo a la devolución", fontWeight = FontWeight.Bold, maxLines = 2, softWrap = true, textAlign = androidx.compose.ui.text.style.TextAlign.Center) }

        if (drafts.isNotEmpty()) {
            Text("Artículos incluidos (${drafts.size})", color = Color.White, fontWeight = FontWeight.Bold)
            drafts.forEach { draft ->
                Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
                    PanelCard(
                        draft.line.description,
                        "${quantity(draft.quantityMilliUnits)} · ${money(draft.amountCents)} · " +
                            if (draft.condition == "restock") "Reintegrar inventario" else "Dañado"
                    )
                    TextButton(onClick = { drafts = drafts.filterNot { it.line.id == draft.line.id } }) {
                        Text("Quitar artículo", color = Red, fontWeight = FontWeight.SemiBold, maxLines = 1, softWrap = false, overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis)
                    }
                }
            }
            val total = drafts.fold(0L) { sum, draft -> Math.addExact(sum, draft.amountCents) }
            Text("Total de devolución: ${money(total)}", color = Gold, fontWeight = FontWeight.Bold)
        }

        Field("Motivo de la devolución", reason, { reason = it })
        FlowRow(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            FilterChip(
                selected = settlement == "credit",
                onClick = { settlement = "credit" },
                enabled = (sale?.balanceCents ?: 0L) > 0L,
                label = { Text("Crédito a la cuenta") }
            )
            FilterChip(
                selected = settlement == "refund",
                onClick = { settlement = "refund" },
                enabled = (sale?.paidCents ?: 0L) > 0L,
                label = { Text("Reembolso") }
            )
        }
        if (settlement == "refund") {
            PanelCard("Reembolso pendiente", "La devolución se registrará ahora. La caja o el banco solo se actualizarán cuando confirmes la entrega real del dinero.")
        }
        if (error != null) Text(error!!, color = Red, fontSize = 13.sp, lineHeight = 18.sp)
        Button(
            enabled = sale != null && drafts.isNotEmpty() && reason.isNotBlank() && !busy,
            onClick = {
                busy = true
                error = null
                scope.launch {
                    try {
                        save(operationId, operationCreatedAt, sale!!, drafts, reason, settlement, "Sin clasificar")
                        drafts = emptyList()
                        reason = ""
                        operationId = UUID.randomUUID().toString()
                        operationCreatedAt = LocalDateTime.now().toString()
                    } catch (e: CancellationException) {
                        throw e
                    } catch (cancelled: kotlinx.coroutines.CancellationException) { throw cancelled }
catch (e: Exception) {
                        error = e.message ?: "No se pudo registrar la devolución."
                    } finally {
                        busy = false
                    }
                }
            },
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(14.dp),
            colors = ButtonDefaults.buttonColors(containerColor = Blue, contentColor = Navy)
        ) { Text(if (busy) "Guardando…" else "Registrar devolución completa", fontWeight = FontWeight.Bold, maxLines = 2, softWrap = true, textAlign = androidx.compose.ui.text.style.TextAlign.Center) }

        if (history.isNotEmpty()) {
            Text("Devoluciones anteriores", color = Color.White, fontWeight = FontWeight.Bold)
            history.forEach { item ->
                val settlementLabel = if (item.settlement == "credit") "Crédito aplicado"
                    else if (item.refundStatus == "completed") "Reembolsado en ${item.paymentMethod} · ${item.refundCompletedAt?.take(16)}"
                    else "Reembolso pendiente"
                PanelCard(
                    "${item.createdAt.take(10)} · ${money(item.amountCents)}",
                    settlementLabel + " · " + item.reason
                )
                if (item.settlement == "refund" && item.refundStatus == "pending") {
                    Column(modifier = Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        OutlinedButton(onClick = { scope.launch { runCatching { completeRefund(item.id, "Efectivo", null); history = loadReturns(saleId) }.onFailure { error = it.message ?: "No se pudo completar el reembolso." } } }, modifier = Modifier.fillMaxWidth()) { Text("Entregado en efectivo", maxLines = 2, softWrap = true, textAlign = androidx.compose.ui.text.style.TextAlign.Center) }
                        Box {
                            val activeAccounts = bankAccounts.filter { it.active && it.currency == BusinessCurrency.code }
                            val selectedAccount = activeAccounts.firstOrNull { it.id == selectedRefundBankAccountId }
                            OutlinedButton(onClick = { refundBankExpanded = true }, enabled = activeAccounts.isNotEmpty(), modifier = Modifier.fillMaxWidth()) {
                                Text(selectedAccount?.let { "Cuenta: ${it.bankName} · ${it.accountName} · ${it.currency}" } ?: "Seleccionar cuenta bancaria para el reembolso")
                            }
                            DropdownMenu(expanded = refundBankExpanded, onDismissRequest = { refundBankExpanded = false }) {
                                activeAccounts.forEach { account -> DropdownMenuItem(text = { Text("${account.bankName} · ${account.accountName} · ${account.currency}") }, onClick = { selectedRefundBankAccountId = account.id; refundBankExpanded = false }) }
                            }
                        }
                        OutlinedButton(
                            onClick = { scope.launch { runCatching { completeRefund(item.id, "Transferencia", selectedRefundBankAccountId.takeIf { bankAccounts.any { account -> account.id == it && account.active && account.currency == BusinessCurrency.code } }); history = loadReturns(saleId) }.onFailure { error = it.message ?: "No se pudo completar el reembolso." } } },
                            enabled = bankAccounts.any { it.active && it.currency == BusinessCurrency.code && it.id == selectedRefundBankAccountId },
                            modifier = Modifier.fillMaxWidth()
                        ) { Text("Entregado por transferencia", maxLines = 2, softWrap = true, textAlign = androidx.compose.ui.text.style.TextAlign.Center) }
                    }
                }
            }
        }
    }
}

private data class PurchaseReturnOption(
    val line: PurchaseLineEntity,
    val returnedQuantityMilliUnits: Long,
    val returnedAmountCents: Long,
    val netLineAmountCents: Long,
    val stockAvailableMilliUnits: Long
) {
    val availableQuantityMilliUnits: Long
        get() = minOf(line.quantityMilliUnits - returnedQuantityMilliUnits, stockAvailableMilliUnits)
}

private data class PurchaseReturnDraftLine(
    val line: PurchaseLineEntity,
    val quantityMilliUnits: Long,
    val amountCents: Long
)

@Composable
private fun PurchaseReturnEditor(
    purchases: List<PurchaseEntity>,
    bankAccounts: List<BankAccountEntity>,
    loadLines: suspend (String) -> List<PurchaseReturnOption>,
    loadReturns: suspend (String) -> List<PurchaseReturnEntity>,
    completeRefund: suspend (String, String, String?) -> Unit,
    save: suspend (String, String, PurchaseEntity, List<PurchaseReturnDraftLine>, String, String, String) -> Unit
) {
    var purchaseId by rememberSaveable { mutableStateOf("") }
    var operationId by rememberSaveable { mutableStateOf(UUID.randomUUID().toString()) }
    var operationCreatedAt by rememberSaveable { mutableStateOf(LocalDateTime.now().toString()) }
    var initializedPurchaseId by rememberSaveable { mutableStateOf("") }
    var options by remember { mutableStateOf(emptyList<PurchaseReturnOption>()) }
    var history by remember { mutableStateOf(emptyList<PurchaseReturnEntity>()) }
    var selectedLineId by rememberSaveable { mutableStateOf("") }
    var qty by rememberSaveable { mutableStateOf("1") }
    var reason by rememberSaveable { mutableStateOf("") }
    var settlement by rememberSaveable { mutableStateOf("credit") }
    var refundPaymentMethod by rememberSaveable { mutableStateOf("Efectivo") }
    var refundMethodExpanded by remember { mutableStateOf(false) }
    var selectedRefundBankAccountId by rememberSaveable { mutableStateOf("") }
    var refundBankExpanded by remember { mutableStateOf(false) }
    var drafts by rememberSaveable(
        stateSaver = listSaver<List<PurchaseReturnDraftLine>, String>(
            save = { lines -> lines.flatMap { draft ->
                listOf(
                    draft.line.id, draft.line.purchaseId, draft.line.productId, draft.line.description,
                    draft.line.quantityMilliUnits.toString(), draft.line.unitCostCents.toString(),
                    draft.line.lineTotalCents.toString(), draft.quantityMilliUnits.toString(),
                    draft.amountCents.toString()
                )
            } },
            restore = { saved -> saved.chunked(9).mapNotNull { v ->
                if (v.size != 9) return@mapNotNull null
                val quantity = v[4].toLongOrNull() ?: return@mapNotNull null
                val unitCost = v[5].toLongOrNull() ?: return@mapNotNull null
                val total = v[6].toLongOrNull() ?: return@mapNotNull null
                val draftQty = v[7].toLongOrNull() ?: return@mapNotNull null
                val amount = v[8].toLongOrNull() ?: return@mapNotNull null
                PurchaseReturnDraftLine(
                    PurchaseLineEntity(v[0], v[1], v[2], v[3], quantity, unitCost, total),
                    draftQty, amount
                )
            } }
        )
    ) { mutableStateOf(emptyList()) }
    var purchaseExpanded by remember { mutableStateOf(false) }
    var lineExpanded by remember { mutableStateOf(false) }
    var busy by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    val scope = rememberCoroutineScope()
    val purchase = purchases.firstOrNull { it.id == purchaseId }
    val selected = options.firstOrNull { it.line.id == selectedLineId }

    fun availableFor(option: PurchaseReturnOption): Long {
        val draftedForProduct = drafts.filter { it.line.productId == option.line.productId }
            .fold(0L) { total, draft -> Math.addExact(total, draft.quantityMilliUnits) }
        return (option.availableQuantityMilliUnits - draftedForProduct).coerceAtLeast(0L)
    }

    LaunchedEffect(purchaseId, purchases) {
        if (purchaseId.isBlank()) {
            options = emptyList()
            history = emptyList()
        } else {
            options = loadLines(purchaseId)
            history = loadReturns(purchaseId)
        }
        if (initializedPurchaseId != purchaseId) {
            initializedPurchaseId = purchaseId
            operationId = UUID.randomUUID().toString()
            operationCreatedAt = LocalDateTime.now().toString()
            selectedLineId = ""
            drafts = emptyList()
            qty = "1"
            reason = ""
            settlement = if ((purchase?.balanceCents ?: 0L) > 0L) "credit" else "refund"
            refundPaymentMethod = "Efectivo"
        }
    }

    EditorCard("Devolver mercancía al proveedor") {
        Box {
            OutlinedButton(
                onClick = { purchaseExpanded = true },
                modifier = Modifier.fillMaxWidth(),
                enabled = purchases.isNotEmpty(),
                shape = RoundedCornerShape(14.dp),
                colors = ButtonDefaults.outlinedButtonColors(contentColor = Blue)
            ) {
                if (purchase == null) Text("Seleccionar compra", textAlign = androidx.compose.ui.text.style.TextAlign.Center)
                else Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text("Compra ${purchase.id.take(8)}", textAlign = androidx.compose.ui.text.style.TextAlign.Center)
                    Text("Total: ${money(purchase.totalCents)}", textAlign = androidx.compose.ui.text.style.TextAlign.Center)
                    Text("Saldo: ${money(purchase.balanceCents)}", color = Blue, fontWeight = FontWeight.Bold, textAlign = androidx.compose.ui.text.style.TextAlign.Center)
                }
            }
            DropdownMenu(expanded = purchaseExpanded, onDismissRequest = { purchaseExpanded = false }) {
                purchases.filter { it.status != "cancelled" && it.totalCents > 0L }.forEach { item ->
                    DropdownMenuItem(
                        text = { Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                            Text("Compra ${item.id.take(8)}")
                            Text("Total: ${money(item.totalCents)}")
                            Text("Saldo: ${money(item.balanceCents)}", color = Blue, fontWeight = FontWeight.Bold)
                        } },
                        onClick = { purchaseId = item.id; purchaseExpanded = false }
                    )
                }
            }
        }
        Box {
            OutlinedButton(
                onClick = { lineExpanded = true },
                modifier = Modifier.fillMaxWidth(),
                enabled = options.any { option ->
                    availableFor(option) > 0L && drafts.none { it.line.id == option.line.id }
                },
                shape = RoundedCornerShape(14.dp),
                colors = ButtonDefaults.outlinedButtonColors(contentColor = Blue)
            ) {
                Text(selected?.line?.description ?: "Agregar artículo de la compra", maxLines = 2, softWrap = true, textAlign = androidx.compose.ui.text.style.TextAlign.Center, overflow = TextOverflow.Ellipsis)
            }
            DropdownMenu(expanded = lineExpanded, onDismissRequest = { lineExpanded = false }) {
                options.filter { option ->
                    availableFor(option) > 0L && drafts.none { it.line.id == option.line.id }
                }.forEach { option ->
                    val line = option.line
                    DropdownMenuItem(
                        text = { Text("${line.description}\nDisponible: ${quantity(availableFor(option))}", maxLines = 2, softWrap = true, textAlign = androidx.compose.ui.text.style.TextAlign.Center, overflow = TextOverflow.Ellipsis) },
                        onClick = { selectedLineId = line.id; lineExpanded = false; qty = "1" }
                    )
                }
            }
        }
        if (selected != null) {
            Text(
                "Cantidad todavía disponible: ${quantity(availableFor(selected))}",
                color = Muted,
                fontSize = 12.sp
            )
        }
        Field("Cantidad a devolver", qty, { qty = it }, KeyboardType.Decimal)
        Button(
            enabled = selected != null && !busy,
            onClick = {
                try {
                    val quantity = milli(qty)
                    require(quantity > 0L) { "La cantidad debe ser positiva." }
                    val available = availableFor(selected!!)
                    require(quantity <= available) { "La cantidad supera lo que queda disponible para devolver." }
                    val cumulativeQuantity = Math.addExact(selected.returnedQuantityMilliUnits, quantity)
                    val cumulativeAmount = com.gestiopro.app.domain.calculateProportionalAmountCents(
                        selected.netLineAmountCents, selected.line.quantityMilliUnits, cumulativeQuantity
                    )
                    val amount = Math.subtractExact(cumulativeAmount, selected.returnedAmountCents)
                    require(amount > 0L) { "El costo calculado debe ser mayor que cero." }
                    drafts = drafts + PurchaseReturnDraftLine(selected.line, quantity, amount)
                    selectedLineId = ""
                    qty = "1"
                    error = null
                } catch (cancelled: kotlinx.coroutines.CancellationException) { throw cancelled }
catch (e: Exception) {
                    error = e.message ?: "No se pudo agregar el artículo."
                }
            },
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(14.dp),
            colors = ButtonDefaults.buttonColors(containerColor = Blue, contentColor = Navy)
        ) { Text("Agregar artículo", fontWeight = FontWeight.Bold) }

        if (drafts.isNotEmpty()) {
            Text("Artículos a devolver (${drafts.size})", color = Color.White, fontWeight = FontWeight.Bold)
            drafts.forEach { draft ->
                Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
                    PanelCard(draft.line.description, "${quantity(draft.quantityMilliUnits)} · ${money(draft.amountCents)}")
                    TextButton(onClick = { drafts = drafts.filterNot { it.line.id == draft.line.id } }) {
                        Text("Quitar artículo", maxLines = 1, softWrap = false, overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis)
                    }
                }
            }
            val total = drafts.fold(0L) { sum, draft -> Math.addExact(sum, draft.amountCents) }
            Text("Total de devolución: ${money(total)}", color = Gold, fontWeight = FontWeight.Bold)
        }

        Field("Motivo de la devolución", reason, { reason = it })
        FlowRow(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            FilterChip(
                selected = settlement == "credit",
                onClick = { settlement = "credit" },
                enabled = (purchase?.balanceCents ?: 0L) > 0L,
                label = { Text("Crédito del proveedor") }
            )
            FilterChip(
                selected = settlement == "refund",
                onClick = { settlement = "refund" },
                enabled = (purchase?.paidCents ?: 0L) > 0L,
                label = { Text("Dinero reembolsado") }
            )
        }
        if (settlement == "refund") {
            PanelCard("Reembolso pendiente de recibir", "La devolución se registrará ahora. La caja o el banco solo se actualizarán cuando confirmes que el proveedor entregó el dinero.")
        }
        if (error != null) Text(error!!, color = Red, fontSize = 13.sp, lineHeight = 18.sp)
        Button(
            enabled = purchase != null && drafts.isNotEmpty() && reason.isNotBlank() && !busy,
            onClick = {
                busy = true
                error = null
                scope.launch {
                    try {
                        save(operationId, operationCreatedAt, purchase!!, drafts, reason, settlement, "Sin clasificar")
                        drafts = emptyList()
                        reason = ""
                        operationId = UUID.randomUUID().toString()
                        operationCreatedAt = LocalDateTime.now().toString()
                    } catch (e: CancellationException) {
                        throw e
                    } catch (cancelled: kotlinx.coroutines.CancellationException) { throw cancelled }
catch (e: Exception) {
                        error = e.message ?: "No se pudo registrar la devolución al proveedor."
                    } finally {
                        busy = false
                    }
                }
            },
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(14.dp),
            colors = ButtonDefaults.buttonColors(containerColor = Blue, contentColor = Navy)
        ) { Text(if (busy) "Guardando…" else "Registrar devolución al proveedor", fontWeight = FontWeight.Bold, maxLines = 2, softWrap = true, textAlign = androidx.compose.ui.text.style.TextAlign.Center) }

        if (history.isNotEmpty()) {
            Text("Devoluciones anteriores", color = Color.White, fontWeight = FontWeight.Bold)
            history.forEach { item ->
                PanelCard(
                    "${item.createdAt.take(10)} · ${money(item.amountCents)}",
                    (if (item.settlement == "credit") "Crédito aplicado"
                    else if (item.refundStatus == "completed") "Reembolso recibido en ${item.paymentMethod} · ${item.refundCompletedAt?.take(16)}"
                    else "Reembolso pendiente de recibir") + " · " + item.reason
                )
                if (item.settlement == "refund" && item.refundStatus == "pending") {
                    Column(modifier = Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        OutlinedButton(onClick = { scope.launch { runCatching { completeRefund(item.id, "Efectivo", null); history = loadReturns(purchaseId) }.onFailure { error = it.message ?: "No se pudo completar el reembolso." } } }, modifier = Modifier.fillMaxWidth()) { Text("Recibido en efectivo", maxLines = 2, softWrap = true, textAlign = androidx.compose.ui.text.style.TextAlign.Center) }
                        Box {
                            val activeAccounts = bankAccounts.filter { it.active && it.currency == BusinessCurrency.code }
                            val selectedAccount = activeAccounts.firstOrNull { it.id == selectedRefundBankAccountId }
                            OutlinedButton(onClick = { refundBankExpanded = true }, enabled = activeAccounts.isNotEmpty(), modifier = Modifier.fillMaxWidth()) {
                                Text(selectedAccount?.let { "Cuenta: ${it.bankName} · ${it.accountName} · ${it.currency}" } ?: "Seleccionar cuenta bancaria donde se recibió")
                            }
                            DropdownMenu(expanded = refundBankExpanded, onDismissRequest = { refundBankExpanded = false }) {
                                activeAccounts.forEach { account -> DropdownMenuItem(text = { Text("${account.bankName} · ${account.accountName} · ${account.currency}") }, onClick = { selectedRefundBankAccountId = account.id; refundBankExpanded = false }) }
                            }
                        }
                        OutlinedButton(
                            onClick = { scope.launch { runCatching { completeRefund(item.id, "Transferencia", selectedRefundBankAccountId.takeIf { bankAccounts.any { account -> account.id == it && account.active && account.currency == BusinessCurrency.code } }); history = loadReturns(purchaseId) }.onFailure { error = it.message ?: "No se pudo completar el reembolso." } } },
                            enabled = bankAccounts.any { it.active && it.currency == BusinessCurrency.code && it.id == selectedRefundBankAccountId },
                            modifier = Modifier.fillMaxWidth()
                        ) { Text("Recibido por transferencia", maxLines = 2, softWrap = true, textAlign = androidx.compose.ui.text.style.TextAlign.Center) }
                    }
                }
            }
        }
    }
}

internal data class DraftTransactionLine(
    val product: ProductEntity?,
    val quantityMilliUnits: Long,
    val unitPriceCents: Long,
    val serviceId: String? = null,
    val description: String = product?.name.orEmpty(),
    val unitCostCents: Long? = product?.costCents,
    val appointmentId: String? = null
) {
    val lineTotalCents: Long get() = com.gestiopro.app.domain.calculateLineTotalCents(quantityMilliUnits, unitPriceCents)
}

internal fun appendDraftTransactionLine(
    cart: List<DraftTransactionLine>,
    product: ProductEntity,
    quantityMilliUnits: Long,
    unitPriceCents: Long,
    isSale: Boolean
): List<DraftTransactionLine> {
    require(quantityMilliUnits > 0L) { "La cantidad debe ser mayor que cero." }
    require(unitPriceCents > 0L) { "El precio debe ser mayor que cero." }
    if (isSale) {
        require(product.active) { "No se puede vender un producto inactivo." }
    }

    val existingQuantity = cart.asSequence()
        .filter { it.product?.id == product.id }
        .fold(0L) { total, line -> Math.addExact(total, line.quantityMilliUnits) }
    val combinedQuantity = Math.addExact(existingQuantity, quantityMilliUnits)
    if (isSale) {
        require(combinedQuantity <= product.stockMilliUnits) {
            "La cantidad supera la existencia disponible."
        }
    }

    val samePriceIndex = cart.indexOfFirst {
        it.product?.id == product.id && it.unitPriceCents == unitPriceCents
    }
    if (samePriceIndex < 0) {
        return cart + DraftTransactionLine(product, quantityMilliUnits, unitPriceCents)
    }

    return cart.toMutableList().also { lines ->
        val previous = lines[samePriceIndex]
        lines[samePriceIndex] = previous.copy(
            quantityMilliUnits = Math.addExact(previous.quantityMilliUnits, quantityMilliUnits)
        )
    }
}

internal fun transactionEditorUsesSideBySideLayout(widthDp: Int): Boolean =
    widthDp >= 840

internal fun filterTransactionProducts(
    products: List<ProductEntity>,
    query: String,
    isSale: Boolean
): List<ProductEntity> {
    val normalizedQuery = query.trim()
    return products.asSequence()
        .filter { !isSale || (it.active && it.stockMilliUnits > 0L) }
        .filter {
            normalizedQuery.isBlank() ||
                it.name.contains(normalizedQuery, ignoreCase = true) ||
                it.sku.contains(normalizedQuery, ignoreCase = true)
        }
        .sortedWith(
            compareBy<ProductEntity> { it.name.trim().lowercase(Locale.ROOT) }
                .thenBy { it.sku.lowercase(Locale.ROOT) }
        )
        .toList()
}

internal fun suggestedSaleProducts(
    recentlySold: List<ProductEntity>,
    cart: List<DraftTransactionLine>,
    limit: Int = 8,
    coPurchased: List<ProductEntity> = emptyList()
): List<ProductEntity> {
    require(limit >= 0) { "El límite de sugerencias no puede ser negativo." }
    val productIdsInCart = cart.mapNotNullTo(HashSet()) { it.product?.id }
    return (coPurchased.asSequence() + recentlySold.asSequence())
        .filter { it.active && it.stockMilliUnits > 0L && it.id !in productIdsInCart }
        .distinctBy { it.id }
        .take(limit)
        .toList()
}

internal fun previewInitialPaymentCents(totalCents: Long, rawInput: String): Long? {
    if (totalCents < 0L) return null
    return runCatching { cents(rawInput) }
        .getOrNull()
        ?.coerceAtMost(totalCents)
}
internal fun initialPaymentValidationError(totalCents: Long, rawInput: String): String? {
    if (totalCents < 0L) return "El total de la venta no es válido."
    val paymentCents = runCatching { cents(rawInput) }.getOrElse {
        return "Introduce un abono válido y no negativo."
    }
    return if (paymentCents > totalCents) {
        "El abono inicial no puede superar el total de la venta."
    } else null
}
internal fun servicePriceDraftKey(serviceId: String?, appointmentId: String?): String =
    "${serviceId.orEmpty()}:${appointmentId.orEmpty()}"

internal fun hasInvalidServicePriceDraft(
    cart: List<DraftTransactionLine>,
    drafts: Map<String, String>
): Boolean = cart.any { line ->
    if (line.serviceId == null) return@any false
    val raw = drafts[servicePriceDraftKey(line.serviceId, line.appointmentId)] ?: return@any false
    val parsedCents = runCatching {
        BigDecimal(raw.trim().replace(",", "."))
            .setScale(2, RoundingMode.HALF_UP)
            .movePointRight(2)
            .longValueExact()
    }.getOrNull()
    parsedCents == null || parsedCents <= 0L || parsedCents != line.unitPriceCents
}

internal fun appendDraftServiceLine(
    cart: List<DraftTransactionLine>,
    service: ServiceEntity,
    quantityMilliUnits: Long = 1000L,
    unitPriceCents: Long = service.priceCents,
    appointmentId: String? = null
): List<DraftTransactionLine> {
    require(quantityMilliUnits > 0L) { "La cantidad debe ser mayor que cero." }
    require(unitPriceCents > 0L) { "El precio del servicio debe ser mayor que cero." }
    // A completed appointment may be invoiced only once. Repeated UI actions,
    // state restoration or retries must not increase its billed quantity.
    if (appointmentId != null && cart.any { it.appointmentId == appointmentId }) {
        return cart
    }
    val samePriceIndex = cart.indexOfFirst {
        it.serviceId == service.id &&
            it.unitPriceCents == unitPriceCents &&
            it.appointmentId == appointmentId
    }
    if (samePriceIndex < 0) {
        return cart + DraftTransactionLine(
            product = null, quantityMilliUnits = quantityMilliUnits,
            unitPriceCents = unitPriceCents, serviceId = service.id,
            description = service.name, unitCostCents = service.estimatedCostCents,
            appointmentId = appointmentId
        )
    }
    return cart.toMutableList().also { lines ->
        val previous = lines[samePriceIndex]
        lines[samePriceIndex] = previous.copy(
            quantityMilliUnits = Math.addExact(previous.quantityMilliUnits, quantityMilliUnits)
        )
    }
}

internal fun adjustDraftTransactionLineQuantity(
    cart: List<DraftTransactionLine>,
    lineIndex: Int,
    deltaMilliUnits: Long,
    isSale: Boolean
): List<DraftTransactionLine> {
    require(deltaMilliUnits == 1000L || deltaMilliUnits == -1000L) {
        "El ajuste debe ser de una unidad."
    }
    require(lineIndex in cart.indices) { "El artículo ya no está en el carrito." }
    val line = cart[lineIndex]
    val updatedQuantity = Math.addExact(line.quantityMilliUnits, deltaMilliUnits)
    if (updatedQuantity <= 0L) return cart.toMutableList().also { it.removeAt(lineIndex) }

    if (isSale && line.product != null) {
        require(line.product.active || deltaMilliUnits < 0L) {
            "No se puede aumentar la cantidad de un producto inactivo."
        }
        val otherQuantity = cart.asSequence()
            .filterIndexed { itemIndex, item -> itemIndex != lineIndex && item.product?.id == line.product.id }
            .fold(0L) { total, item -> Math.addExact(total, item.quantityMilliUnits) }
        require(Math.addExact(otherQuantity, updatedQuantity) <= line.product.stockMilliUnits) {
            "La cantidad supera la existencia disponible."
        }
    }
    return cart.toMutableList().also {
        it[lineIndex] = line.copy(quantityMilliUnits = updatedQuantity)
    }
}

internal fun adjustDraftTransactionLineQuantity(
    cart: List<DraftTransactionLine>,
    line: DraftTransactionLine,
    deltaMilliUnits: Long,
    isSale: Boolean
): List<DraftTransactionLine> {
    val index = cart.indexOf(line)
    require(index >= 0) { "El artículo ya no está en el carrito." }
    return adjustDraftTransactionLineQuantity(cart, index, deltaMilliUnits, isSale)
}

@Composable
private fun BarcodeScanButton(
    products: List<ProductEntity>,
    dao: GestionProDao,
    onProductFound: (ProductEntity) -> Unit,
    onUnknownCode: (String) -> Unit,
    modifier: Modifier = Modifier,
    selectedProduct: ProductEntity? = null,
    requireSelectionForScan: Boolean = false,
    scanSessionKey: String = ""
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var scanError by remember { mutableStateOf<String?>(null) }
    var scanning by remember { mutableStateOf(false) }
    var scannedCodes by rememberSaveable(scanSessionKey) {
        mutableStateOf(emptyList<String>())
    }
    var processingCodes by rememberSaveable(scanSessionKey) {
        mutableStateOf(emptyList<String>())
    }

    fun resolveBarcode(code: String) {
        val normalizedCode = code.trim()
        if (normalizedCode.isEmpty()) {
            scanError = "El código leído está vacío. Intenta nuevamente."
            return
        }
        if (scannedCodes.any { it.equals(normalizedCode, ignoreCase = true) } ||
            processingCodes.any { it.equals(normalizedCode, ignoreCase = true) }
        ) {
            scanError = "Este código ya fue escaneado o se está procesando en esta compra."
            return
        }
        processingCodes = processingCodes + normalizedCode
        scope.launch {
            try {
                val product = withContext(Dispatchers.IO) {
                    dao.findActiveProductByBarcode(normalizedCode)
                }
                if (product != null) {
                    if (selectedProduct != null && product.id != selectedProduct.id) {
                        scanError = "Este código ya pertenece a ${product.name}, no a ${selectedProduct.name}."
                    } else {
                        scannedCodes = scannedCodes + normalizedCode
                        onProductFound(selectedProduct ?: product)
                        scanError = null
                    }
                } else if (selectedProduct != null) {
                    withContext(Dispatchers.IO) {
                        dao.associatePurchaseBarcode(selectedProduct.id, normalizedCode)
                    }
                    scannedCodes = scannedCodes + normalizedCode
                    onProductFound(selectedProduct)
                    scanError = null
                } else {
                    onUnknownCode(normalizedCode)
                    scanError = "No se encontró un producto activo con ese código."
                }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (failure: Exception) {
                scanError = failure.localizedMessage
                    ?: "No se pudo consultar el producto. Intenta nuevamente."
            } finally {
                processingCodes = processingCodes.filterNot {
                    it.equals(normalizedCode, ignoreCase = true)
                }
            }
        }
    }

    Column(modifier = modifier, verticalArrangement = Arrangement.spacedBy(4.dp)) {
        OutlinedButton(
            onClick = {
                if (!scanning) {
                    scanError = null
                    scanning = true
                    try {
                        GmsBarcodeScanning.getClient(context).startScan()
                            .addOnSuccessListener { barcode ->
                                val code = barcode.rawValue?.trim().orEmpty()
                                if (code.isBlank()) {
                                    scanError = "No se pudo leer el código. Intenta nuevamente."
                                } else {
                                    resolveBarcode(code)
                                }
                            }
                            .addOnCanceledListener {
                                // Cancelar el escáner es una acción normal del usuario.
                                scanError = null
                            }
                            .addOnFailureListener { failure ->
                                scanError = failure.localizedMessage
                                    ?: "No se pudo iniciar el lector. Comprueba Google Play Services."
                            }
                            .addOnCompleteListener {
                                scanning = false
                            }
                    } catch (cancelled: CancellationException) {
                        scanning = false
                        throw cancelled
                    } catch (failure: Exception) {
                        scanning = false
                        scanError = failure.localizedMessage
                            ?: "No se pudo abrir la cámara. Comprueba Google Play Services e intenta nuevamente."
                    }
                }
            },
            enabled = !scanning && (!requireSelectionForScan || selectedProduct != null),
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(14.dp),
            colors = ButtonDefaults.outlinedButtonColors(contentColor = Blue)
        ) {
            Icon(Icons.Filled.QrCodeScanner, contentDescription = null)
            Spacer(Modifier.width(8.dp))
            Text(if (scanning) "Abriendo lector…" else if (selectedProduct != null) "Escanear unidad de este producto" else "Escanear con cámara")
        }
        if (scanError != null) Text(scanError!!, color = Red, fontSize = 12.sp)
    }
}

@Composable
private fun MultiItemTransactionEditor(title: String, parties: List<Pair<String, String>>, products: List<ProductEntity>, isSale: Boolean, dao: GestionProDao, businessName: String = "", servicesEnabled: Boolean = true, agendaEnabled: Boolean = true, defaultSaleEntryMode: String = "CATALOG", defaultPurchaseEntryMode: String = "MANUAL", bankAccountsRefreshKey: Int = 0, save: suspend (String, String?, List<DraftTransactionLine>, String, String, String, String?, String, String?, String, String?, Long?, String, Long?, String?) -> Unit) {
    var operationId by rememberSaveable { mutableStateOf(UUID.randomUUID().toString()) }
    var purchaseEntryMode by rememberSaveable(isSale, defaultPurchaseEntryMode) { mutableStateOf(defaultPurchaseEntryMode) }
    var saleEntryMode by rememberSaveable(isSale, defaultSaleEntryMode) { mutableStateOf(defaultSaleEntryMode) }
    var showRecentProducts by rememberSaveable { mutableStateOf(false) }
    var saleOptionsExpanded by rememberSaveable { mutableStateOf(false) }
    var partyId by rememberSaveable { mutableStateOf("") }
    var partyExpanded by remember { mutableStateOf(false) }
    var productId by rememberSaveable { mutableStateOf("") }
    var productExpanded by remember { mutableStateOf(false) }
    var productSearchQuery by rememberSaveable { mutableStateOf("") }
    var serviceExpanded by remember { mutableStateOf(false) }
    var serviceSearchQuery by rememberSaveable { mutableStateOf("") }
    var services by remember { mutableStateOf(emptyList<ServiceEntity>()) }
    var completedAppointments by remember { mutableStateOf(emptyList<AppointmentEntity>()) }
    var appointmentServiceSelection by remember { mutableStateOf<ServiceEntity?>(null) }
    var qtyText by rememberSaveable { mutableStateOf("1") }
    var priceText by rememberSaveable { mutableStateOf("") }
    var discount by rememberSaveable { mutableStateOf("0") }
    var discountExpanded by rememberSaveable { mutableStateOf(false) }
    var delivery by rememberSaveable { mutableStateOf("0") }
    var deliveryEnabled by rememberSaveable { mutableStateOf(false) }
    var initialPayment by rememberSaveable { mutableStateOf("0") }
    var initialPaymentRateText by rememberSaveable { mutableStateOf("") }
    var creditMode by rememberSaveable { mutableStateOf(false) }
    var purchaseCurrencyCode by rememberSaveable(isSale, BusinessCurrency.code) { mutableStateOf(BusinessCurrency.code) }
    var purchaseRateText by rememberSaveable(isSale, BusinessCurrency.code) { mutableStateOf("") }
    var purchaseCurrencyExpanded by remember { mutableStateOf(false) }
    var initialPaymentMethod by rememberSaveable { mutableStateOf("Efectivo") }
    var selectedBankAccountId by rememberSaveable { mutableStateOf("") }
    var bankAccountExpanded by remember { mutableStateOf(false) }
    var availableBankAccounts by remember { mutableStateOf(emptyList<BankAccountEntity>()) }
    LaunchedEffect(dao, BusinessCurrency.code, bankAccountsRefreshKey, isSale, creditMode, purchaseCurrencyCode) {
        availableBankAccounts = runCatching { withContext(Dispatchers.IO) {
            dao.activeBankAccounts().filter {
                it.currency == BusinessCurrency.code || (!isSale && (creditMode || it.currency == purchaseCurrencyCode))
            }
        } }.getOrDefault(emptyList())
        if (availableBankAccounts.none { it.id == selectedBankAccountId }) selectedBankAccountId = ""
    }
    var paymentMethodExpanded by remember { mutableStateOf(false) }
    var due by rememberSaveable { mutableStateOf("") }
    // Persist both product and service snapshots so a draft survives Activity recreation.
    var cart by rememberSaveable(
        stateSaver = listSaver<List<DraftTransactionLine>, String>(
            save = { lines: List<DraftTransactionLine> ->
                listOf("V2") + lines.flatMap { line ->
                    listOf(
                        if (line.product != null) "PRODUCT" else "SERVICE",
                        line.product?.id ?: line.serviceId.orEmpty(),
                        line.description,
                        line.unitCostCents?.toString().orEmpty(),
                        line.quantityMilliUnits.toString(),
                        line.unitPriceCents.toString(),
                        line.appointmentId.orEmpty()
                    )
                }
            },
            restore = { saved: List<String> ->
                val versionTwo = saved.firstOrNull() == "V2"
                val chunks = if (versionTwo) saved.drop(1).chunked(7) else saved.chunked(6)
                chunks.mapNotNull { fields ->
                    if (fields.size != (if (versionTwo) 7 else 6)) return@mapNotNull null
                    val quantity = fields[4].toLongOrNull() ?: return@mapNotNull null
                    val price = fields[5].toLongOrNull() ?: return@mapNotNull null
                    val cost = fields[3].toLongOrNull()
                    val appointmentId = if (versionTwo) fields[6].ifBlank { null } else null
                    when (fields[0]) {
                        "PRODUCT" -> {
                            val product = products.firstOrNull { it.id == fields[1] } ?: return@mapNotNull null
                            DraftTransactionLine(product, quantity, price)
                        }
                        "SERVICE" -> DraftTransactionLine(
                            product = null, quantityMilliUnits = quantity, unitPriceCents = price,
                            serviceId = fields[1], description = fields[2], unitCostCents = cost,
                            appointmentId = appointmentId
                        )
                        else -> null
                    }
                }
            }
        )
    ) { mutableStateOf<List<DraftTransactionLine>>(emptyList()) }
    var servicePriceDrafts by remember { mutableStateOf(emptyMap<String, String>()) }
    var error by remember { mutableStateOf<String?>(null) }
    var busy by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    var recentlySold by remember { mutableStateOf<List<ProductEntity>>(emptyList()) }
    // Cross-sell suggestions are derived from existing sale history; no parallel catalog or schema is introduced.
    var coPurchasedProducts by remember { mutableStateOf<List<ProductEntity>>(emptyList()) }
    LaunchedEffect(isSale, products, servicesEnabled, agendaEnabled) {
        recentlySold = if (isSale) withContext(Dispatchers.IO) {
            runCatching { dao.recentlySoldProducts(8) }.getOrDefault(emptyList())
        } else emptyList()
        services = if (isSale && servicesEnabled) withContext(Dispatchers.IO) {
            runCatching { dao.allServices().filter { it.active } }.getOrDefault(emptyList())
        } else emptyList()
        completedAppointments = if (isSale && agendaEnabled) withContext(Dispatchers.IO) {
            runCatching { dao.completedUnbilledAppointments() }.getOrDefault(emptyList())
        } else emptyList()
    }
    val cartProductIds = cart.mapNotNull { it.product?.id }.distinct().sorted()
    LaunchedEffect(isSale, cartProductIds) {
        coPurchasedProducts = if (isSale && cartProductIds.isNotEmpty()) {
            withContext(Dispatchers.IO) {
                runCatching { dao.productsOftenBoughtWith(cartProductIds, 8) }
                    .getOrDefault(emptyList())
            }
        } else emptyList()
    }
    val context = LocalContext.current
    fun addScannedProduct(product: ProductEntity) {
        try {
            if (!isSale && purchaseCurrencyCode != BusinessCurrency.code) {
                productId = product.id
                priceText = ""
                qtyText = "1"
                error = "Escribe el costo unitario en $purchaseCurrencyCode para este proveedor."
                return
            }
            val unitPrice = if (isSale) product.priceCents else product.costCents
            cart = appendDraftTransactionLine(cart, product, 1000L, unitPrice, isSale)
            if (isSale) {
                productId = ""
                priceText = ""
            } else {
                // Keep the selected purchase product ready for the next unit scan.
                productId = product.id
                priceText = if (purchaseCurrencyCode == BusinessCurrency.code) BigDecimal.valueOf(product.costCents, 2).toPlainString() else ""
            }
            qtyText = "1"
            productExpanded = false
            productSearchQuery = ""
            error = null
        } catch (failure: Exception) {
            error = failure.message ?: "No se pudo agregar el producto. Comprueba su existencia."
        }
    }
    val selected = products.firstOrNull { it.id == productId }
    // Smart suggestions are advisory only: never suggest exhausted items or products already in this sale.
    val suggestedProducts = remember(recentlySold, coPurchasedProducts, cart) {
        suggestedSaleProducts(recentlySold, cart, coPurchased = coPurchasedProducts)
    }
    val filteredServices = remember(services, serviceSearchQuery) {
        val query = serviceSearchQuery.trim()
        services.filter {
            query.isBlank() || it.name.contains(query, ignoreCase = true) ||
                it.category.contains(query, ignoreCase = true) || it.description.contains(query, ignoreCase = true)
        }
            .sortedBy { it.name.lowercase(Locale.ROOT) }
    }
    val filteredProducts = remember(products, productSearchQuery, isSale) {
        filterTransactionProducts(products, productSearchQuery, isSale)
    }
    val subtotal = cart.fold(0L) { sum, item -> Math.addExact(sum, item.lineTotalCents) }
    val transactionCurrencyCode = if (isSale) BusinessCurrency.code else purchaseCurrencyCode
    val transactionCurrency = runCatching { Currency.getInstance(transactionCurrencyCode) }.getOrNull()
    fun displayMoney(value: Long): String {
        if (isSale) return money(value)
        val formatter = NumberFormat.getCurrencyInstance(Locale("es", "DO"))
        transactionCurrency?.let { formatter.currency = it }
        return formatter.format(BigDecimal.valueOf(value, 2))
    }
    val supportedPurchaseCurrencies = remember(BusinessCurrency.code) {
        (Currency.getAvailableCurrencies().asSequence()
            .filter { Money.isCompatibleWithLegacyCentStorage(it.currencyCode) }
            .map { it.currencyCode } + sequenceOf(BusinessCurrency.code))
            .distinct().sorted().toList()
    }
    val purchaseRatePreview = if (!isSale && purchaseCurrencyCode != BusinessCurrency.code) {
        runCatching {
            ExchangeRate.fromDecimal(
                purchaseCurrencyCode, BusinessCurrency.code, purchaseRateText,
                LocalDate.now().toString(), "Tasa indicada al registrar la compra"
            )
        }.getOrNull()
    } else null
    fun convertPurchaseAmountToBase(amountCents: Long): Long {
        if (isSale || purchaseCurrencyCode == BusinessCurrency.code) return amountCents
        val rate = purchaseRatePreview
            ?: throw IllegalArgumentException("Indica una tasa válida: 1 $purchaseCurrencyCode = ? ${BusinessCurrency.code}.")
        return Money.convert(CurrencyAmount(amountCents, purchaseCurrencyCode), rate).minorUnits
    }
    val invalidServicePriceDraft = isSale && hasInvalidServicePriceDraft(cart, servicePriceDrafts)
    // Keep the key amount visible even when the mobile cart is collapsed; this is preview-only UI state.
    val compactDiscountPreview = runCatching { cents(discount) }.getOrDefault(0L).coerceIn(0L, subtotal)
    val compactDeliveryPreview = if (isSale && deliveryEnabled) runCatching { cents(delivery) }.getOrDefault(0L).coerceAtLeast(0L) else 0L
    val compactTotalPreview = runCatching { Math.addExact(subtotal - compactDiscountPreview, compactDeliveryPreview) }.getOrDefault(Long.MAX_VALUE)
    EditorCard(if (isSale) "Venta inteligente" else title, maxWidth = if (isSale) 1200.dp else 760.dp) {
        if (!isSale) {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("MONEDA DE LA COMPRA", color = Color(0xFF8FCBFF), fontSize = 11.sp, fontWeight = FontWeight.Bold)
                Box {
                    OutlinedButton(
                        onClick = { purchaseCurrencyExpanded = true },
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(12.dp),
                        colors = ButtonDefaults.outlinedButtonColors(contentColor = Blue)
                    ) {
                        Text("Moneda de costos: $purchaseCurrencyCode", fontWeight = FontWeight.Bold)
                    }
                    DropdownMenu(expanded = purchaseCurrencyExpanded, onDismissRequest = { purchaseCurrencyExpanded = false }) {
                        supportedPurchaseCurrencies.forEach { code ->
                            DropdownMenuItem(
                                text = { Text("$code${if (code == BusinessCurrency.code) " · Moneda base" else ""}") },
                                onClick = {
                                    if (cart.isNotEmpty()) {
                                        cart = emptyList()
                                        servicePriceDrafts = emptyMap()
                                        error = "Se limpió el detalle porque cambiaste la moneda. Vuelve a agregar los artículos con sus precios en $code."
                                    }
                                    purchaseCurrencyCode = code
                                    purchaseRateText = ""
                                    priceText = ""
                                    purchaseCurrencyExpanded = false
                                }
                            )
                        }
                    }
                }
                if (purchaseCurrencyCode != BusinessCurrency.code) {
                    Field("Tasa de cambio · 1 $purchaseCurrencyCode = ? ${BusinessCurrency.code}", purchaseRateText, { purchaseRateText = it }, KeyboardType.Decimal)
                    Text(
                        "Escribe la tasa acordada con el proveedor. Los costos se convertirán a ${BusinessCurrency.code} para inventario, cuentas por pagar y reportes; se conservarán el importe original y esta tasa.",
                        color = Muted, fontSize = 11.sp, lineHeight = 16.sp
                    )
                    if (purchaseRatePreview == null) Text("La tasa debe ser un número positivo válido.", color = Red, fontSize = 12.sp)
                    else Text("Tasa aplicada: 1 $purchaseCurrencyCode = ${purchaseRatePreview.rate.toPlainString()} ${BusinessCurrency.code}", color = Gold, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                    Text("El abono y la cuenta bancaria se registran en ${BusinessCurrency.code}; la factura del proveedor permanece en $purchaseCurrencyCode.", color = Muted, fontSize = 11.sp, lineHeight = 16.sp)
                } else {
                    Text("La compra se registrará directamente en la moneda base ${BusinessCurrency.code}.", color = Muted, fontSize = 11.sp)
                }
            }
        }
        if (isSale) {
            Column(
                modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp))
                    .background(
                        Brush.linearGradient(
                            colors = listOf(
                                Color(0xFF123B62),
                                Color(0xFF182A50),
                                Color(0xFF12434A)
                            )
                        )
                    )
                    .border(1.dp, Color(0xFF42CFFF).copy(alpha = 0.48f), RoundedCornerShape(16.dp))
                    .padding(horizontal = 14.dp, vertical = 9.dp),
                verticalArrangement = Arrangement.spacedBy(2.dp)
            ) {
                Text(
                    businessName.ifBlank { "Punto de venta" },
                    color = Color.White, fontSize = 17.sp, fontWeight = FontWeight.ExtraBold,
                    maxLines = 1, overflow = TextOverflow.Ellipsis
                )
                Text(
                    "VENTA · Busca, agrega y cobra",
                    color = Color(0xFF8EDBFF), fontSize = 10.sp, fontWeight = FontWeight.Bold
                )
            }
        }
        Surface(
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(16.dp),
            color = Panel,
            border = androidx.compose.foundation.BorderStroke(1.dp, Blue.copy(alpha = 0.30f))
        ) {
            Column(
                modifier = Modifier.fillMaxWidth().padding(horizontal = 10.dp, vertical = 8.dp),
                verticalArrangement = Arrangement.spacedBy(5.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(if (isSale) "CLIENTE DE LA VENTA" else "PROVEEDOR DE LA COMPRA", color = Muted, fontSize = 10.sp, fontWeight = FontWeight.Bold)
                    Text(if (partyId.isBlank()) "OCASIONAL" else "SELECCIONADO", color = Blue, fontSize = 9.sp, fontWeight = FontWeight.ExtraBold)
                }
                Box {
                    OutlinedButton(
                        onClick = { partyExpanded = true },
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(12.dp),
                        colors = ButtonDefaults.outlinedButtonColors(contentColor = Blue)
                    ) {
                        Text(
                            parties.firstOrNull { it.first == partyId }?.second ?: if (isSale) "Cliente ocasional" else "Sin proveedor",
                            maxLines = 2,
                            softWrap = true,
                            textAlign = androidx.compose.ui.text.style.TextAlign.Center
                        )
                    }
                    DropdownMenu(expanded = partyExpanded, onDismissRequest = { partyExpanded = false }) {
                        DropdownMenuItem(text = { Text(if (isSale) "Cliente ocasional" else "Sin proveedor", maxLines = 1, overflow = TextOverflow.Ellipsis) }, onClick = { partyId = ""; partyExpanded = false })
                        parties.forEach { p -> DropdownMenuItem(text = { Text(p.second, maxLines = 2, softWrap = true, textAlign = androidx.compose.ui.text.style.TextAlign.Center, overflow = TextOverflow.Ellipsis) }, onClick = { partyId = p.first; partyExpanded = false }) }
                    }
                }
            }
        }
        BoxWithConstraints(modifier = Modifier.fillMaxWidth()) {
            val sideBySide = isSale && transactionEditorUsesSideBySideLayout(maxWidth.value.toInt())
            val phoneLayout = maxWidth < 600.dp
            var mobileCartExpanded by rememberSaveable(isSale, phoneLayout) {
                // Keep the transaction summary visible while allowing more room for product entry on phones.
                // Tablets retain the full cart beside the editor.
                mutableStateOf(!phoneLayout)
            }
            FlowRow(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(16.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Column(
                    modifier = Modifier.fillMaxWidth(if (sideBySide && mobileCartExpanded) 0.49f else 1f),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                            if (isSale) {
                                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    OutlinedButton(
                                        onClick = { saleEntryMode = "CATALOG" }, modifier = Modifier.weight(1f),
                                        shape = RoundedCornerShape(12.dp),
                                        colors = ButtonDefaults.outlinedButtonColors(containerColor = if (saleEntryMode == "CATALOG") Blue.copy(alpha = 0.20f) else Color.Transparent, contentColor = if (saleEntryMode == "CATALOG") Blue else Muted)
                                    ) { Text("Buscar producto", fontWeight = FontWeight.Bold, maxLines = 2, softWrap = true, textAlign = androidx.compose.ui.text.style.TextAlign.Center) }
                                    OutlinedButton(
                                        onClick = { saleEntryMode = "BARCODE" }, modifier = Modifier.weight(1f),
                                        shape = RoundedCornerShape(12.dp),
                                        colors = ButtonDefaults.outlinedButtonColors(containerColor = if (saleEntryMode == "BARCODE") Blue.copy(alpha = 0.20f) else Color.Transparent, contentColor = if (saleEntryMode == "BARCODE") Blue else Muted)
                                    ) { Text("Escanear código", fontWeight = FontWeight.Bold, maxLines = 2, softWrap = true, textAlign = androidx.compose.ui.text.style.TextAlign.Center) }
                                }
                                if (saleEntryMode == "BARCODE") {
                                    BarcodeScanButton(
                                        products = products, dao = dao,
                                        onProductFound = { addScannedProduct(it) },
                                        onUnknownCode = { code ->
                                            productSearchQuery = code
                                            saleEntryMode = "CATALOG"
                                            error = "No existe un producto activo con el código $code."
                                        }
                                    )
                                    Text("Escanea el producto y se agregará directamente al carrito.", color = Muted, fontSize = 11.sp)
                                } else {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Text("Catálogo", color = Color.White, fontSize = 15.sp, fontWeight = FontWeight.Bold)
                                    OutlinedButton(
                                        onClick = { serviceSearchQuery = ""; serviceExpanded = true },
                                        enabled = services.isNotEmpty(),
                                        shape = RoundedCornerShape(12.dp),
                                        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 7.dp),
                                        colors = ButtonDefaults.outlinedButtonColors(contentColor = Color(0xFF08DFFF))
                                    ) {
                                        Icon(Icons.Filled.Build, contentDescription = null, modifier = Modifier.size(16.dp))
                                        Spacer(Modifier.width(6.dp))
                                        Text(if (services.isEmpty()) "Sin servicios" else "Agregar servicio · ${services.size}", fontSize = 11.sp, fontWeight = FontWeight.Bold)
                                    }
                                }
                                OutlinedTextField(
                                    value = productSearchQuery,
                                    onValueChange = { productSearchQuery = it },
                                    modifier = Modifier.fillMaxWidth(),
                                    singleLine = true,
                                    placeholder = { Text("Buscar por nombre o código SKU") },
                                    leadingIcon = { Icon(Icons.Filled.Search, contentDescription = null, tint = Blue) },
                                    trailingIcon = {
                                        if (productSearchQuery.isNotBlank()) {
                                            IconButton(onClick = { productSearchQuery = "" }) {
                                                Icon(Icons.Filled.Close, contentDescription = "Limpiar búsqueda")
                                            }
                                        }
                                    },
                                    shape = RoundedCornerShape(14.dp)
                                )
                                Text(
                                    "${filteredProducts.size} producto(s) disponibles · toca uno para preparar la venta",
                                    color = Muted,
                                    fontSize = 11.sp
                                )
                                if (filteredProducts.isEmpty()) {
                                    Surface(
                                        modifier = Modifier.fillMaxWidth(),
                                        shape = RoundedCornerShape(14.dp),
                                        color = Panel,
                                        border = androidx.compose.foundation.BorderStroke(1.dp, Blue.copy(alpha = 0.22f))
                                    ) {
                                        Text(
                                            "No hay productos activos con existencia que coincidan con la búsqueda.",
                                            modifier = Modifier.padding(16.dp),
                                            color = Muted,
                                            fontSize = 12.sp
                                        )
                                    }
                                } else {
                                    LazyVerticalGrid(
                                        columns = GridCells.Adaptive(minSize = if (phoneLayout) 148.dp else 148.dp),
                                        modifier = Modifier.fillMaxWidth().heightIn(max = if (phoneLayout) 400.dp else 480.dp),
                                        horizontalArrangement = Arrangement.spacedBy(if (phoneLayout) 6.dp else 7.dp),
                                        verticalArrangement = Arrangement.spacedBy(if (phoneLayout) 6.dp else 7.dp),
                                        contentPadding = PaddingValues(vertical = 2.dp)
                                    ) {
                                        items(filteredProducts, key = { it.id }) { product ->
                                            IntelligentSalesProductCard(
                                                product = product,
                                                formattedPrice = displayMoney(product.priceCents),
                                                formattedStock = quantity(product.stockMilliUnits),
                                                formattedMargin = displayMoney(product.priceCents - product.costCents),
                                                compact = phoneLayout,
                                                onAdd = {
                                                    if (isSale) {
                                                        productId = product.id
                                                        qtyText = "1"
                                                        priceText = BigDecimal.valueOf(product.priceCents, 2).toPlainString()
                                                        error = null
                                                    } else {
                                                        addScannedProduct(product)
                                                    }
                                                }
                                            )
                                        }
                                    }
                                }
                                if (suggestedProducts.isNotEmpty()) {
                                    TextButton(onClick = { showRecentProducts = !showRecentProducts }) {
                                        Text(if (showRecentProducts) "Ocultar accesos rápidos" else "Mostrar productos recientes", color = Blue, fontSize = 12.sp)
                                    }
                                    if (showRecentProducts) {
                                    Text(
                                        if (coPurchasedProducts.isNotEmpty()) "Suelen comprarse junto a tu selección" else "Acceso rápido · recientes",
                                        color = Muted,
                                        fontSize = 12.sp,
                                        fontWeight = FontWeight.SemiBold
                                    )
                                    Row(
                                        modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        suggestedProducts.forEach { recent ->
                                            AssistChip(
                                                onClick = {
                                                    if (isSale) {
                                                        productId = recent.id
                                                        qtyText = "1"
                                                        priceText = BigDecimal.valueOf(recent.priceCents, 2).toPlainString()
                                                        error = null
                                                    } else {
                                                        addScannedProduct(recent)
                                                    }
                                                },
                                                label = {
                                                    Column(verticalArrangement = Arrangement.spacedBy(1.dp)) {
                                                        Text(recent.name, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                                        Text(displayMoney(recent.priceCents), maxLines = 1, fontSize = 10.sp, color = Muted)
                                                    }
                                                },
                                                leadingIcon = { Icon(Icons.Filled.History, contentDescription = null) }
                                            )
                                        }
                                    }
                                }
                                }
                                }
                            }
                            if (!isSale) {
                                Text("¿Cómo quieres registrar esta compra?", color = Color.White, fontSize = 13.sp, fontWeight = FontWeight.Bold)
                                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    OutlinedButton(
                                        onClick = { purchaseEntryMode = "MANUAL" }, modifier = Modifier.weight(1f),
                                        shape = RoundedCornerShape(12.dp),
                                        colors = ButtonDefaults.outlinedButtonColors(containerColor = if (purchaseEntryMode == "MANUAL") Blue.copy(alpha = 0.20f) else Color.Transparent, contentColor = if (purchaseEntryMode == "MANUAL") Blue else Muted)
                                    ) { Text("Manual", fontWeight = FontWeight.Bold) }
                                    OutlinedButton(
                                        onClick = { purchaseEntryMode = "BARCODE" }, modifier = Modifier.weight(1f),
                                        shape = RoundedCornerShape(12.dp),
                                        colors = ButtonDefaults.outlinedButtonColors(containerColor = if (purchaseEntryMode == "BARCODE") Blue.copy(alpha = 0.20f) else Color.Transparent, contentColor = if (purchaseEntryMode == "BARCODE") Blue else Muted)
                                    ) { Text("Con código de barras", fontWeight = FontWeight.Bold, maxLines = 2, softWrap = true, textAlign = androidx.compose.ui.text.style.TextAlign.Center) }
                                }
                                Text(if (purchaseEntryMode == "MANUAL") "Añade productos indicando cantidad y costo." else "Selecciona un producto y escanea cada unidad recibida.", color = Muted, fontSize = 11.sp)
                            }
                            if (!isSale) OutlinedButton(
                                onClick = { productSearchQuery = ""; productExpanded = true },
                                modifier = Modifier.fillMaxWidth(),
                                enabled = products.isNotEmpty(),
                                shape = RoundedCornerShape(14.dp),
                                colors = ButtonDefaults.outlinedButtonColors(contentColor = Blue)
                            ) {
                                Text(selected?.name ?: if (isSale) "Elegir producto para preparar venta" else "Buscar y seleccionar producto", maxLines = 2, softWrap = true, textAlign = androidx.compose.ui.text.style.TextAlign.Center)
                            }
                            if (!isSale && productExpanded) {
                                androidx.compose.ui.window.Dialog(onDismissRequest = { productExpanded = false }) {
                                    Surface(
                                        modifier = Modifier.fillMaxWidth().widthIn(max = 520.dp).heightIn(max = (LocalConfiguration.current.screenHeightDp * 0.76f).coerceIn(260f, 620f).dp),
                                        shape = RoundedCornerShape(24.dp),
                                        color = Navy,
                                        border = androidx.compose.foundation.BorderStroke(1.dp, Blue.copy(alpha = 0.65f)),
                                        shadowElevation = 20.dp
                                    ) {
                                        Column(
                                            Modifier.fillMaxWidth().padding(18.dp),
                                            verticalArrangement = Arrangement.spacedBy(12.dp)
                                        ) {
                                            Text("Seleccionar producto", color = Color.White, fontSize = 20.sp, fontWeight = FontWeight.Bold)
                                            Text("Busca por nombre o código SKU.", color = Muted, fontSize = 13.sp)
                                            OutlinedTextField(
                                                value = productSearchQuery,
                                                onValueChange = { productSearchQuery = it },
                                                modifier = Modifier.fillMaxWidth(),
                                                singleLine = true,
                                                placeholder = { Text("Nombre del producto o código SKU") },
                                                leadingIcon = { Icon(Icons.Filled.Search, contentDescription = null, tint = Blue) },
                                                trailingIcon = {
                                                    if (productSearchQuery.isNotEmpty()) {
                                                        IconButton(onClick = { productSearchQuery = "" }) {
                                                            Icon(Icons.Filled.Close, contentDescription = "Limpiar búsqueda")
                                                        }
                                                    }
                                                },
                                                shape = RoundedCornerShape(14.dp)
                                            )
                                            Text(
                                                "${filteredProducts.size} producto(s)",
                                                color = Blue,
                                                fontSize = 12.sp,
                                                fontWeight = FontWeight.SemiBold
                                            )
                                            if (filteredProducts.isEmpty()) {
                                                Box(
                                                    Modifier.fillMaxWidth().heightIn(min = 110.dp),
                                                    contentAlignment = Alignment.Center
                                                ) {
                                                    Text("No se encontraron productos con ese nombre o SKU.", color = Muted, textAlign = androidx.compose.ui.text.style.TextAlign.Center)
                                                }
                                            } else {
                                                LazyColumn(
                                                    modifier = Modifier.fillMaxWidth().heightIn(max = (LocalConfiguration.current.screenHeightDp * 0.38f).coerceIn(120f, 390f).dp),
                                                    verticalArrangement = Arrangement.spacedBy(6.dp)
                                                ) {
                                                    items(filteredProducts, key = { it.id }) { product ->
                                                        TextButton(
                                                            onClick = {
                                                                productId = product.id
                                                                priceText = if (isSale || purchaseCurrencyCode == BusinessCurrency.code) BigDecimal.valueOf(if (isSale) product.priceCents else product.costCents, 2).toPlainString() else ""
                                                                productExpanded = false
                                                                productSearchQuery = ""
                                                            },
                                                            modifier = Modifier.fillMaxWidth(),
                                                            colors = ButtonDefaults.textButtonColors(
                                                                contentColor = Color.White,
                                                                containerColor = if (product.id == productId) Blue.copy(alpha = 0.20f) else Color(0xFF102444)
                                                            ),
                                                            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 10.dp)
                                                        ) {
                                                            Row(
                                                                Modifier.fillMaxWidth(),
                                                                horizontalArrangement = Arrangement.SpaceBetween,
                                                                verticalAlignment = Alignment.CenterVertically
                                                            ) {
                                                                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                                                                    Text(
                                                                        product.name,
                                                                        color = Color.White,
                                                                        fontSize = 14.sp,
                                                                        fontWeight = FontWeight.SemiBold,
                                                                        maxLines = 2,
                                                                        overflow = TextOverflow.Ellipsis
                                                                    )
                                                                    Text(
                                                                        "SKU: ${product.sku.ifBlank { "Sin código" }}",
                                                                        color = if (product.id == productId) Blue else Muted,
                                                                        fontSize = 11.sp,
                                                                        maxLines = 1,
                                                                        overflow = TextOverflow.Ellipsis
                                                                    )
                                                                }
                                                                Spacer(Modifier.width(12.dp))
                                                                Text(
                                                                    "Stock: ${quantity(product.stockMilliUnits)}",
                                                                    color = Green,
                                                                    fontSize = 12.sp,
                                                                    fontWeight = FontWeight.Medium
                                                                )
                                                            }
                                                        }
                                                        HorizontalDivider(color = Blue.copy(alpha = 0.12f))
                                                    }
                                                }
                                            }
                                            TextButton(
                                                onClick = { productExpanded = false; productSearchQuery = "" },
                                                modifier = Modifier.align(Alignment.End)
                                            ) { Text("Cerrar", color = Blue) }
                                        }
                                    }
                                }
                            }
                            appointmentServiceSelection?.let { pendingService ->
                                val eligibleAppointments = completedAppointments.filter { appointment ->
                                    (appointment.customerId == null ||
                                        (partyId.isNotBlank() && appointment.customerId == partyId)) &&
                                        (appointment.serviceId == null || appointment.serviceId == pendingService.id) &&
                                        cart.none { it.appointmentId == appointment.id }
                                }
                                AlertDialog(
                                    onDismissRequest = { appointmentServiceSelection = null },
                                    shape = RoundedCornerShape(22.dp),
                                    containerColor = Color(0xFF101D3A),
                                    titleContentColor = Color.White,
                                    textContentColor = Color(0xFFC2D5EE),
                                    title = { Text("Vincular una cita realizada", color = Color.White) },
                                    text = {
                                        Column(Modifier.fillMaxWidth().background(Brush.linearGradient(listOf(Color(0xFF153B5D), Color(0xFF172747), Color(0xFF251B45))), RoundedCornerShape(16.dp)).padding(12.dp).heightIn(max = (LocalConfiguration.current.screenHeightDp * 0.42f).coerceIn(180f, 520f).dp).verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                            Text(
                                                "El servicio se factura desde Ventas. La Agenda solo administra citas y recordatorios; no realiza cobros.",
                                                color = Muted, fontSize = 13.sp
                                            )
                                            if (eligibleAppointments.isEmpty()) {
                                                Text("No hay citas completadas y disponibles para este cliente y servicio.", color = Muted, fontSize = 12.sp)
                                            } else {
                                                eligibleAppointments.take(8).forEach { appointment ->
                                                    TextButton(
                                                        onClick = {
                                                            runCatching {
                                                                cart = appendDraftServiceLine(cart, pendingService, appointmentId = appointment.id)
                                                                error = null
                                                            }.onFailure { error = it.message ?: "No se pudo vincular la cita." }
                                                            appointmentServiceSelection = null
                                                            serviceExpanded = false
                                                            serviceSearchQuery = ""
                                                        },
                                                        modifier = Modifier.fillMaxWidth()
                                                    ) {
                                                        Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                                            Text(appointment.title, color = Color.White, fontWeight = FontWeight.SemiBold)
                                                            Text(
                                                                "${appointment.scheduledAt.replace('T', ' ')} · ${appointment.durationMinutes} min",
                                                                color = Muted, fontSize = 11.sp
                                                            )
                                                        }
                                                    }
                                                }
                                            }
                                        }
                                    },
                                    confirmButton = {
                                        TextButton(onClick = {
                                            runCatching { cart = appendDraftServiceLine(cart, pendingService); error = null }
                                                .onFailure { error = it.message ?: "No se pudo agregar el servicio." }
                                            appointmentServiceSelection = null
                                            serviceExpanded = false
                                            serviceSearchQuery = ""
                                        }) { Text("Agregar sin vincular", color = Color(0xFF08DFFF)) }
                                    },
                                    dismissButton = {
                                        TextButton(onClick = { appointmentServiceSelection = null }) { Text("Cancelar", color = Muted) }
                                    }
                                )
                            }
                            if (isSale) {
                                if (serviceExpanded) {
                                    androidx.compose.ui.window.Dialog(onDismissRequest = { serviceExpanded = false }) {
                                        Surface(
                                            modifier = Modifier.fillMaxWidth().widthIn(max = 520.dp).heightIn(max = (LocalConfiguration.current.screenHeightDp * 0.76f).coerceIn(260f, 620f).dp),
                                            shape = RoundedCornerShape(24.dp),
                                            color = Navy,
                                            border = androidx.compose.foundation.BorderStroke(1.dp, Color(0xFF08DFFF).copy(alpha = 0.65f)),
                                            shadowElevation = 20.dp
                                        ) {
                                            Column(Modifier.fillMaxWidth().padding(18.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                                                Text("Seleccionar servicio", color = Color.White, fontSize = 20.sp, fontWeight = FontWeight.Bold)
                                                Text("Busca por nombre, categoría o descripción. Se agrega a la misma venta que los productos.", color = Muted, fontSize = 13.sp)
                                                OutlinedTextField(
                                                    value = serviceSearchQuery,
                                                    onValueChange = { serviceSearchQuery = it },
                                                    modifier = Modifier.fillMaxWidth(),
                                                    singleLine = true,
                                                    placeholder = { Text("Nombre, categoría o descripción del servicio") },
                                                    leadingIcon = { Icon(Icons.Filled.Search, contentDescription = null, tint = Color(0xFF08DFFF)) },
                                                    trailingIcon = {
                                                        if (serviceSearchQuery.isNotEmpty()) IconButton(onClick = { serviceSearchQuery = "" }) {
                                                            Icon(Icons.Filled.Close, contentDescription = "Limpiar búsqueda")
                                                        }
                                                    },
                                                    shape = RoundedCornerShape(14.dp)
                                                )
                                                Text("${filteredServices.size} servicio(s)", color = Color(0xFF08DFFF), fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                                                if (filteredServices.isEmpty()) {
                                                    Box(Modifier.fillMaxWidth().heightIn(min = 110.dp), contentAlignment = Alignment.Center) {
                                                        Text("No se encontraron servicios con ese criterio.", color = Muted, textAlign = androidx.compose.ui.text.style.TextAlign.Center)
                                                    }
                                                } else {
                                                    LazyColumn(Modifier.fillMaxWidth().heightIn(max = (LocalConfiguration.current.screenHeightDp * 0.38f).coerceIn(120f, 390f).dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                                        items(filteredServices, key = { it.id }) { service ->
                                                            TextButton(
                                                                onClick = {
                                                                    val appointmentsForService = completedAppointments.filter {
                                                                        it.serviceId == null || it.serviceId == service.id
                                                                    }
                                                                    if (partyId.isBlank() && appointmentsForService.any { it.customerId != null }) {
                                                                        error = "Selecciona el cliente antes de vincular una cita realizada."
                                                                    } else {
                                                                        val matchingAppointments = appointmentsForService.filter {
                                                                            it.customerId == null || it.customerId == partyId
                                                                        }
                                                                        val eligibleAppointments = matchingAppointments.filter { appointment ->
                                                                            cart.none { it.appointmentId == appointment.id }
                                                                        }
                                                                        if (matchingAppointments.isNotEmpty()) {
                                                                            if (eligibleAppointments.isNotEmpty()) {
                                                                                appointmentServiceSelection = service
                                                                            } else {
                                                                                error = "La cita correspondiente ya está vinculada a una venta."
                                                                            }
                                                                        } else {
                                                                            runCatching { cart = appendDraftServiceLine(cart, service); error = null }
                                                                                .onFailure { error = it.message ?: "No se pudo agregar el servicio." }
                                                                            serviceExpanded = false
                                                                            serviceSearchQuery = ""
                                                                        }
                                                                    }
                                                                },
                                                                modifier = Modifier.fillMaxWidth(),
                                                                colors = ButtonDefaults.textButtonColors(contentColor = Color.White, containerColor = Color(0xFF102444)),
                                                                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 10.dp)
                                                            ) {
                                                                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                                                                    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                                                                        Text(service.name, color = Color.White, fontSize = 14.sp, fontWeight = FontWeight.SemiBold, maxLines = 2, overflow = TextOverflow.Ellipsis)
                                                                        Text("${service.category} · ${service.durationMinutes} min", color = Muted, fontSize = 11.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                                                    }
                                                                    Spacer(Modifier.width(12.dp))
                                                                    Text(displayMoney(service.priceCents), color = Color(0xFF08DFFF), fontSize = 12.sp, fontWeight = FontWeight.Bold)
                                                                }
                                                            }
                                                            HorizontalDivider(color = Color(0xFF08DFFF).copy(alpha = 0.12f))
                                                        }
                                                    }
                                                }
                                                TextButton(onClick = { serviceExpanded = false; serviceSearchQuery = "" }, modifier = Modifier.align(Alignment.End)) { Text("Cerrar", color = Color(0xFF08DFFF)) }
                                            }
                                        }
                                    }
                                }
                            }
                                                                        if (isSale) {
                            }
                            if (selected != null) {
                                Text(
                                    "Seleccionado: ${selected.name} · Existencia: ${quantity(selected.stockMilliUnits)}",
                                    color = Blue, fontSize = 12.sp, fontWeight = FontWeight.SemiBold,
                                    maxLines = 2, overflow = TextOverflow.Ellipsis
                                )
                            }
                            if (!isSale && purchaseEntryMode == "BARCODE") {
                                val scannedUnits = cart.filter { it.product?.id == selected?.id }
                                    .sumOf { it.quantityMilliUnits } / 1000L
                                BarcodeScanButton(
                                    products = products,
                                    dao = dao,
                                    onProductFound = { addScannedProduct(it) },
                                    onUnknownCode = { code ->
                                        error = "Selecciona primero el producto al que pertenece el código $code."
                                    },
                                    selectedProduct = selected,
                                    requireSelectionForScan = true,
                                    scanSessionKey = operationId,
                                    modifier = Modifier.fillMaxWidth()
                                )
                                Text(
                                    if (selected == null) "1. Selecciona el producto recibido. 2. Escanea sus unidades; cada lectura suma una unidad automáticamente." 
                                    else "Producto listo · $scannedUnits unidad(es) añadidas. Escanea la siguiente; no necesitas pulsar «Agregar al detalle».",
                                    color = Muted, fontSize = 11.sp
                                )
                            }
                            Surface(
                                modifier = Modifier.fillMaxWidth(),
                                shape = RoundedCornerShape(20.dp),
                                color = Color(0xFF0A1D35),
                                border = androidx.compose.foundation.BorderStroke(1.dp, Color(0xFF42CFFF).copy(alpha = 0.28f)),
                                shadowElevation = 5.dp
                            ) {
                                Column(
                                    modifier = Modifier.fillMaxWidth().padding(14.dp),
                                    verticalArrangement = Arrangement.spacedBy(10.dp)
                                ) {
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.SpaceBetween
                                    ) {
                                        Text(
                                            if (isSale) "CONFIGURAR ARTÍCULO" else "ENTRADA DE COMPRA",
                                            color = Color(0xFF8FCBFF),
                                            fontSize = 11.sp,
                                            fontWeight = FontWeight.Bold,
                                            letterSpacing = 1.sp
                                        )
                                        Text(
                                            if (isSale) "VENTA" else "COMPRA",
                                            color = Color(0xFF08DFFF),
                                            fontSize = 10.sp,
                                            fontWeight = FontWeight.Bold
                                        )
                                    }
                                    if (isSale || purchaseEntryMode == "MANUAL") {
                                        Field(if (isSale) "Cantidad a vender (editable)" else "Cantidad recibida", qtyText, { qtyText = it }, KeyboardType.Decimal)
                                    }
                                    val linePreview = if (isSale) runCatching {
                                        com.gestiopro.app.domain.calculateLineTotalCents(milli(qtyText), cents(priceText))
                                    }.getOrNull() else null
                                    if (isSale) {
                                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                            OutlinedButton(
                                                onClick = {
                                                    val current = runCatching { milli(qtyText) }.getOrDefault(1000L)
                                                    qtyText = quantity((current - 1000L).coerceAtLeast(1000L))
                                                },
                                                enabled = selected != null, modifier = Modifier.weight(1f),
                                                shape = RoundedCornerShape(12.dp)
                                            ) { Text("− 1 unidad") }
                                            OutlinedButton(
                                                onClick = {
                                                    val current = runCatching { milli(qtyText) }.getOrDefault(1000L)
                                                    qtyText = quantity(Math.addExact(current, 1000L))
                                                },
                                                enabled = selected != null, modifier = Modifier.weight(1f),
                                                shape = RoundedCornerShape(12.dp)
                                            ) { Text("+ 1 unidad") }
                                        }
                                        Field("Precio por unidad (editable)", priceText, { priceText = it }, KeyboardType.Decimal)
                                        if (linePreview != null && selected != null) {
                                            Surface(
                                                modifier = Modifier.fillMaxWidth(),
                                                shape = RoundedCornerShape(12.dp),
                                                color = Color(0xFF102D43),
                                                border = androidx.compose.foundation.BorderStroke(1.dp, Gold.copy(alpha = 0.38f))
                                            ) {
                                                Row(
                                                    modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 10.dp),
                                                    horizontalArrangement = Arrangement.SpaceBetween,
                                                    verticalAlignment = Alignment.CenterVertically
                                                ) {
                                                    Text("Importe de esta línea", color = Color(0xFFB9D5E8), fontSize = 12.sp)
                                                    Text(displayMoney(linePreview), color = Gold, fontSize = 16.sp, fontWeight = FontWeight.ExtraBold)
                                                }
                                            }
                                        }
                                    } else if (purchaseEntryMode == "MANUAL") {
                                        Field("Costo unitario (${transactionCurrency?.getSymbol(Locale("es", "DO")) ?: transactionCurrencyCode})", priceText, { priceText = it }, KeyboardType.Decimal)
                                    }
                                    if (isSale || purchaseEntryMode == "MANUAL") {
                                        Button(
                                            enabled = selected != null && qtyText.isNotBlank() && priceText.isNotBlank(),
                                            onClick = {
                                                try {
                                                    val qty = milli(qtyText)
                                                    val price = cents(priceText)
                                                    cart = appendDraftTransactionLine(cart, selected!!, qty, price, isSale)
                                                    // Keep the selected item and its price ready for another quantity entry.
                                                    // This avoids reselecting the same product after every manual purchase line.
                                                    qtyText = "1"
                                                    error = null
                                                } catch (cancelled: kotlinx.coroutines.CancellationException) { throw cancelled }
                                                catch (e: Exception) { error = e.message ?: "Revisa los datos del artículo." }
                                            },
                                            modifier = Modifier.fillMaxWidth(),
                                            shape = RoundedCornerShape(14.dp),
                                            colors = ButtonDefaults.buttonColors(containerColor = Blue)
                                        ) {
                                            Text(if (isSale) "Agregar al carrito · ${linePreview?.let(::displayMoney) ?: "—"}" else "Añadir al detalle de compra", fontWeight = FontWeight.Bold, maxLines = 2, softWrap = true, textAlign = androidx.compose.ui.text.style.TextAlign.Center)
                                        }
                                    }
                                }
                            }
                }
                Surface(
                        modifier = Modifier.fillMaxWidth().background(
                            Brush.linearGradient(
                                colors = listOf(Color(0xFF102B4A), Color(0xFF10243F), Color(0xFF123A43))
                            ),
                            RoundedCornerShape(18.dp)
                        ),
                        shape = RoundedCornerShape(18.dp),
                        color = Color.Transparent,
                        border = androidx.compose.foundation.BorderStroke(1.dp, Color(0xFF42CFFF).copy(alpha = 0.42f)),
                        shadowElevation = 3.dp
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 10.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(
                                modifier = Modifier.weight(1f),
                                verticalArrangement = Arrangement.spacedBy(2.dp)
                            ) {
                                Text(if (isSale) "Carrito · ${cart.size} líneas" else "Detalle de compra · ${cart.size} líneas", color = Color.White, fontWeight = FontWeight.SemiBold)
                                if (isSale) {
                                    Text("Subtotal · ${displayMoney(subtotal)}", color = Color(0xFF8FCBFF), fontWeight = FontWeight.SemiBold, fontSize = 12.sp)
                                    Text("Total estimado · ${displayMoney(compactTotalPreview)}", color = Gold, fontWeight = FontWeight.ExtraBold, fontSize = 14.sp)
                                } else {
                                    Text(displayMoney(subtotal), color = Color(0xFF8FCBFF), fontWeight = FontWeight.Bold)
                                }
                            }
                            Button(
                                onClick = { mobileCartExpanded = !mobileCartExpanded },
                                shape = RoundedCornerShape(12.dp),
                                contentPadding = androidx.compose.foundation.layout.PaddingValues(horizontal = 8.dp, vertical = 8.dp)
                            ) {
                                Text(
                                    if (mobileCartExpanded) "Ocultar" else if (isSale) "Ver carrito" else "Ver detalle",
                                    fontSize = 11.sp,
                                    maxLines = 1,
                                    softWrap = false
                                )
                            }
                        }
                    }
                if (mobileCartExpanded) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth(if (sideBySide) 0.49f else 1f)
                        .background(Navy, RoundedCornerShape(18.dp))
                        .border(1.dp, Blue.copy(alpha = 0.30f), RoundedCornerShape(18.dp))
                        .padding(14.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                            Text(
                                if (isSale) "Carrito de venta" else "Detalle de compra",
                                color = Color.White,
                                fontSize = 15.sp,
                                fontWeight = FontWeight.Bold
                            )
                            Text(
                                if (cart.isEmpty()) "Carrito · vacío" else "Carrito · ${cart.size} línea(s) · ${cart.sumOf { it.quantityMilliUnits }.let(::quantity)} unidades",
                                color = if (cart.isEmpty()) Muted else Blue,
                                fontSize = 13.sp,
                                fontWeight = FontWeight.Bold
                            )
                            if (cart.isEmpty()) Text(if (isSale) "Agrega productos o servicios para comenzar la venta." else "Agrega productos para comenzar la compra.", color = Muted, fontSize = 12.sp)
                            cart.forEachIndexed { itemIndex, item ->
                                val servicePriceKey = servicePriceDraftKey(item.serviceId, item.appointmentId)
                                Card(
                                    modifier = Modifier.fillMaxWidth(),
                                    shape = RoundedCornerShape(14.dp),
                                    colors = CardDefaults.cardColors(containerColor = Color(0xFF101B3A)),
                                    border = androidx.compose.foundation.BorderStroke(1.dp, Color(0xFF16D9FF).copy(alpha = 0.26f))
                                ) {
                                    Row(
                                        Modifier.fillMaxWidth().background(Brush.linearGradient(listOf(Color(0xFF123D62), Color(0xFF111D3C), Color(0xFF172B4B)))).padding(horizontal = 12.dp, vertical = 10.dp),
                                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                                            Text(item.description, color = Color.White, fontWeight = FontWeight.SemiBold, fontSize = 14.sp, maxLines = 2, softWrap = true, overflow = TextOverflow.Ellipsis)
                                            Text(
                                                if (item.product != null) "Producto · inventario"
                                                else if (item.appointmentId != null) "Servicio · cita vinculada"
                                                else "Servicio · sin descuento de existencias",
                                                color = Muted, fontSize = 10.sp
                                            )
                                            if (isSale && item.serviceId != null) {
                                                val servicePriceText = servicePriceDrafts[servicePriceKey]
                                                    ?: BigDecimal.valueOf(item.unitPriceCents, 2).toPlainString()
                                                OutlinedTextField(
                                                    value = servicePriceText,
                                                    onValueChange = { raw ->
                                                        servicePriceDrafts = servicePriceDrafts + (servicePriceKey to raw)
                                                        runCatching {
                                                            val adjustedPrice = cents(raw)
                                                            require(adjustedPrice > 0L) { "El precio del servicio debe ser mayor que cero." }
                                                            cart = cart.mapIndexed { index, line ->
                                                                if (index == itemIndex) line.copy(
                                                                    unitPriceCents = adjustedPrice
                                                                ) else line
                                                            }
                                                            error = null
                                                        }.onFailure { error = it.message ?: "Precio de servicio inválido." }
                                                    },
                                                    modifier = Modifier.fillMaxWidth(),
                                                    singleLine = true,
                                                    label = { Text("Precio del servicio (${BusinessCurrency.symbol()})", maxLines = 2, softWrap = true, overflow = TextOverflow.Ellipsis) },
                                                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                                                    shape = RoundedCornerShape(10.dp)
                                                )
                                            } else {
                                                Text(
                                                    quantity(item.quantityMilliUnits) + " × " + displayMoney(item.unitPriceCents),
                                                    color = Muted,
                                                    fontSize = 13.sp,
                                                    maxLines = 2,
                                                    softWrap = true,
                                                    overflow = TextOverflow.Ellipsis
                                                )
                                            }
                                        }
                                        Column(horizontalAlignment = Alignment.End, verticalArrangement = Arrangement.spacedBy(3.dp)) {
                                            Text(
                                                displayMoney(item.lineTotalCents),
                                                color = Color(0xFF08DFFF),
                                                fontWeight = FontWeight.Bold,
                                                fontSize = 13.sp,
                                                maxLines = 1,
                                                softWrap = false,
                                                overflow = TextOverflow.Ellipsis
                                            )
                                            Row(
                                                verticalAlignment = Alignment.CenterVertically,
                                                horizontalArrangement = Arrangement.spacedBy(2.dp)
                                            ) {
                                                TextButton(
                                                    onClick = {
                                                        runCatching {
                                                            cart = adjustDraftTransactionLineQuantity(cart, itemIndex, -1000L, isSale)
                                                            error = null
                                                        }.onFailure { error = it.message ?: "No se pudo reducir la cantidad." }
                                                    },
                                                    contentPadding = PaddingValues(horizontal = 7.dp, vertical = 0.dp)
                                                ) { Text("−", color = Color.White, fontSize = 18.sp) }
                                                TextButton(
                                                    onClick = {
                                                        runCatching {
                                                            cart = adjustDraftTransactionLineQuantity(cart, itemIndex, 1000L, isSale)
                                                            error = null
                                                        }.onFailure { error = it.message ?: "No se pudo aumentar la cantidad." }
                                                    },
                                                    contentPadding = PaddingValues(horizontal = 7.dp, vertical = 0.dp)
                                                ) { Text("+", color = Blue, fontSize = 18.sp) }
                                                TextButton(
                                                    onClick = {
                                                        cart = cart.toMutableList().also { it.removeAt(itemIndex) }
                                                        if (item.serviceId != null) {
                                                            servicePriceDrafts = servicePriceDrafts - servicePriceKey
                                                        }
                                                    },
                                                    contentPadding = PaddingValues(horizontal = 7.dp, vertical = 0.dp)
                                                ) { Text("Quitar", color = Red, fontSize = 11.sp) }
                                            }
                                        }
                                    }
                                }
                            }
                            Text("Subtotal: " + displayMoney(subtotal), color = Color.White, fontWeight = FontWeight.Bold)
                            val discountPreviewForToggle = runCatching { cents(discount) }.getOrDefault(0L).coerceAtLeast(0L)
                            if (isSale) {
                                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                                    TextButton(onClick = { saleOptionsExpanded = !saleOptionsExpanded }) {
                                        Text(
                                            when {
                                                saleOptionsExpanded -> "Ocultar opciones"
                                                discountPreviewForToggle > 0L || deliveryEnabled -> "Opciones aplicadas · editar"
                                                else -> "Más opciones"
                                            },
                                            color = Blue,
                                            fontWeight = FontWeight.SemiBold
                                        )
                                    }
                                }
                            }
                            if (!isSale || saleOptionsExpanded) {
                                FilterChip(
                                    selected = discountExpanded || discountPreviewForToggle > 0L,
                                    onClick = { discountExpanded = !discountExpanded },
                                    label = {
                                        Text(
                                            if (discountPreviewForToggle > 0L) "Descuento aplicado · ${displayMoney(discountPreviewForToggle)}"
                                            else if (discountExpanded) "Ocultar descuento"
                                            else "Agregar descuento"
                                        )
                                    },
                                    colors = androidx.compose.material3.FilterChipDefaults.filterChipColors(
                                        selectedContainerColor = Blue.copy(alpha = 0.22f),
                                        selectedLabelColor = Color.White,
                                        labelColor = Muted
                                    )
                                )
                                if (discountExpanded || discountPreviewForToggle > 0L) {
                                    Field("Descuento (${transactionCurrency?.getSymbol(Locale("es", "DO")) ?: transactionCurrencyCode})", discount, { discount = it }, KeyboardType.Decimal)
                                }
                                if (isSale) {
                                    FilterChip(
                                        selected = deliveryEnabled,
                                        onClick = {
                                            deliveryEnabled = !deliveryEnabled
                                            if (!deliveryEnabled) delivery = "0"
                                        },
                                        label = { Text("Venta con delivery", maxLines = 2, softWrap = true) },
                                        colors = androidx.compose.material3.FilterChipDefaults.filterChipColors(selectedContainerColor = Blue.copy(alpha = 0.22f), selectedLabelColor = Color.White, labelColor = Muted)
                                    )
                                    if (deliveryEnabled) {
                                        Field("Cargo de delivery (${BusinessCurrency.symbol()})", delivery, { delivery = it }, KeyboardType.Decimal)
                                        Text("El cargo se suma al total que pagará el cliente y se mostrará separado en el recibo.", color = Muted, fontSize = 12.sp)
                                    }
                                }
                            }
                            val occasionalSale = isSale && partyId.isBlank()
                            val discountPreview = runCatching { cents(discount) }.getOrDefault(0L).coerceIn(0L, subtotal)
                            val deliveryPreview = if (isSale && deliveryEnabled) runCatching { cents(delivery) }.getOrDefault(0L).coerceAtLeast(0L) else 0L
                            val totalPreview = runCatching { Math.addExact(subtotal - discountPreview, deliveryPreview) }.getOrDefault(Long.MAX_VALUE)
                            val baseTotalPreview = if (isSale || purchaseCurrencyCode == BusinessCurrency.code) totalPreview else runCatching {
                                val baseSubtotal = cart.fold(0L) { sum, line ->
                                    val baseUnit = convertPurchaseAmountToBase(line.unitPriceCents)
                                    Math.addExact(sum, com.gestiopro.app.domain.calculateLineTotalCents(line.quantityMilliUnits, baseUnit))
                                }
                                Math.subtractExact(baseSubtotal, convertPurchaseAmountToBase(discountPreview))
                            }.getOrNull() ?: 0L
                            val selectedInitialPaymentAccount = availableBankAccounts.firstOrNull { it.id == selectedBankAccountId && it.active }
                            val initialPaymentCurrencyCode = if (!isSale && initialPaymentMethod == "Transferencia") {
                                selectedInitialPaymentAccount?.currency ?: BusinessCurrency.code
                            } else BusinessCurrency.code
                            val initialPaymentOriginal = runCatching {
                                when {
                                    !isSale && !creditMode && initialPaymentCurrencyCode == purchaseCurrencyCode &&
                                        initialPaymentCurrencyCode != BusinessCurrency.code ->
                                        CurrencyAmount(totalPreview, purchaseCurrencyCode)
                                    else -> Money.amountFromDecimal(initialPayment, initialPaymentCurrencyCode)
                                }
                            }.getOrNull()
                            val initialPaymentExchangeRate = when {
                                initialPaymentCurrencyCode == BusinessCurrency.code -> null
                                !isSale && !creditMode && initialPaymentCurrencyCode == purchaseCurrencyCode -> purchaseRatePreview
                                else -> runCatching {
                                    ExchangeRate.fromDecimal(
                                        initialPaymentCurrencyCode, BusinessCurrency.code, initialPaymentRateText,
                                        LocalDate.now().toString(), "Tasa indicada al registrar el abono inicial"
                                    )
                                }.getOrNull()
                            }
                            val initialPaymentBaseCents = if (!creditMode) {
                                if (isSale) totalPreview else baseTotalPreview
                            } else initialPaymentOriginal?.let { original ->
                                when {
                                    original.minorUnits == 0L -> 0L
                                    initialPaymentExchangeRate != null -> runCatching { Money.convert(original, initialPaymentExchangeRate).minorUnits }.getOrNull()
                                    initialPaymentCurrencyCode == BusinessCurrency.code -> original.minorUnits
                                    else -> null
                                }
                            }
                            val initialPaymentRateTextForSave = if (
                                !isSale && !creditMode && initialPaymentCurrencyCode == purchaseCurrencyCode &&
                                initialPaymentCurrencyCode != BusinessCurrency.code
                            ) purchaseRateText else initialPaymentRateText
                            val initialPaymentBaseText = initialPaymentBaseCents?.let { BigDecimal.valueOf(it, 2).toPlainString() }
                            val initialPaymentError = if (creditMode && !occasionalSale) {
                                if (initialPaymentBaseText == null) "Indica una tasa válida para convertir el abono a ${BusinessCurrency.code}."
                                else initialPaymentValidationError(if (isSale) totalPreview else baseTotalPreview, initialPaymentBaseText)
                            } else null
                            if (isSale) {
                                val missingCostLines = cart.filter { it.unitCostCents == null }
                                val estimatedCostKnown = missingCostLines.isEmpty()
                                val estimatedCostCents = if (estimatedCostKnown) runCatching {
                                    cart.fold(0L) { accumulated, line ->
                                        val cost = requireNotNull(line.unitCostCents)
                                        val lineCost = com.gestiopro.app.domain.calculateLineTotalCents(line.quantityMilliUnits, cost)
                                        Math.addExact(accumulated, lineCost)
                                    }
                                }.getOrNull() else null
                                val estimatedMarginCents = estimatedCostCents?.let { cost ->
                                    runCatching { Math.subtractExact(subtotal - discountPreview, cost) }.getOrNull()
                                }
                                Card(
                                    modifier = Modifier.fillMaxWidth(),
                                    shape = RoundedCornerShape(16.dp),
                                    colors = CardDefaults.cardColors(containerColor = Color(0xFF101B3A)),
                                    border = androidx.compose.foundation.BorderStroke(1.dp, Gold.copy(alpha = 0.42f))
                                ) {
                                    Column(
                                        modifier = Modifier.fillMaxWidth().background(Brush.linearGradient(listOf(Color(0xFF3A3020), Color(0xFF172744), Color(0xFF111D3C)))).padding(14.dp),
                                        verticalArrangement = Arrangement.spacedBy(7.dp)
                                    ) {
                                        Text("RESUMEN DE LA VENTA", color = Gold, fontSize = 11.sp, fontWeight = FontWeight.ExtraBold, letterSpacing = 1.1.sp)
                                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                                            Text("Subtotal", color = Muted)
                                            Text(displayMoney(subtotal), color = Color.White)
                                        }
                                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                                            Text("Descuento", color = Muted)
                                            Text("− " + displayMoney(discountPreview), color = Color.White)
                                        }
                                        if (deliveryPreview > 0L) {
                                            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                                                Text("Delivery", color = Muted)
                                                Text(displayMoney(deliveryPreview), color = Color.White)
                                            }
                                        }
                                        HorizontalDivider(color = Blue.copy(alpha = 0.28f))
                                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                                            Text("TOTAL A COBRAR", color = Gold, fontWeight = FontWeight.ExtraBold)
                                            Text(displayMoney(totalPreview), color = Gold, fontSize = 19.sp, fontWeight = FontWeight.ExtraBold)
                                        }
                                        if (saleOptionsExpanded) {
                                            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                                                Text("Margen bruto estimado", color = Muted, fontSize = 12.sp)
                                                Text(
                                                    if (estimatedCostKnown && estimatedMarginCents != null) displayMoney(estimatedMarginCents) else "No calculable",
                                                    color = if (estimatedMarginCents != null && estimatedMarginCents >= 0L) Color(0xFF72E6B1) else if (estimatedMarginCents != null) Red else Gold,
                                                    fontSize = 12.sp,
                                                    fontWeight = FontWeight.Bold
                                                )
                                            }
                                            if (estimatedCostKnown && estimatedMarginCents != null) {
                                                Text("Estimación basada en el costo registrado de los artículos y servicios; no incluye el delivery.", color = Muted, fontSize = 10.sp)
                                            } else {
                                                val missingNames = missingCostLines.map { it.description }.distinct().joinToString(", ")
                                                Text(
                                                    "Registra el costo estimado de: $missingNames en el catálogo de servicios/productos para calcular el margen completo.",
                                                    color = Gold,
                                                    fontSize = 10.sp
                                                )
                                            }
                                        }
                                    }
                                }
                            }
                            if (isSale && deliveryPreview > 0L) {
                                Text("Cargo de delivery: " + displayMoney(deliveryPreview), color = Muted, fontSize = 12.sp)
                            }
                            if (occasionalSale) {
                                Text(
                                    "Cliente ocasional: esta venta debe pagarse completa al contado. Para otorgar crédito, registra primero al cliente.",
                                    color = Gold,
                                    fontSize = 12.sp,
                                    fontWeight = FontWeight.SemiBold
                                )
                                Text("Total al contado: " + displayMoney(totalPreview), color = Color.White, fontWeight = FontWeight.Bold)
                                PaymentMethodSelector(value = initialPaymentMethod, onValueChange = { initialPaymentMethod = it })
                            } else {
                                FlowRow(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                                    verticalArrangement = Arrangement.spacedBy(6.dp)
                                ) {
                                    FilterChip(
                                        selected = !creditMode,
                                        onClick = {
                                            creditMode = false
                                            initialPayment = BigDecimal.valueOf(if (isSale) totalPreview else baseTotalPreview, 2).toPlainString()
                                        },
                                        label = { Text("Contado") },
                                        colors = androidx.compose.material3.FilterChipDefaults.filterChipColors(selectedContainerColor = Blue.copy(alpha = 0.22f), selectedLabelColor = Color.White, labelColor = Muted)
                                    )
                                    FilterChip(
                                        selected = creditMode,
                                        onClick = {
                                            creditMode = true
                                            initialPayment = "0"
                                        },
                                        label = { Text("A crédito") },
                                        colors = androidx.compose.material3.FilterChipDefaults.filterChipColors(selectedContainerColor = Blue.copy(alpha = 0.22f), selectedLabelColor = Color.White, labelColor = Muted)
                                    )
                                }
                                if (creditMode) {
                                    Text(
                                        if (isSale) "El saldo quedará pendiente en CxC del cliente." else "El saldo quedará pendiente en CxP del proveedor.",
                                        color = Gold,
                                        fontSize = 12.sp,
                                        fontWeight = FontWeight.SemiBold
                                    )
                                    Field("Abono inicial ($initialPaymentCurrencyCode)", initialPayment, { initialPayment = it }, KeyboardType.Decimal)
                                    if (initialPaymentCurrencyCode != BusinessCurrency.code) {
                                        Field(
                                            "Tasa del abono: 1 $initialPaymentCurrencyCode = ? ${BusinessCurrency.code}",
                                            initialPaymentRateText,
                                            { initialPaymentRateText = it },
                                            KeyboardType.Decimal
                                        )
                                        if (initialPaymentBaseCents != null) {
                                            Text(
                                                "Equivalente aplicado a la deuda: ${BusinessCurrency.code} ${BigDecimal.valueOf(initialPaymentBaseCents, 2).toPlainString()}",
                                                color = Green, fontSize = 12.sp, fontWeight = FontWeight.SemiBold
                                            )
                                        }
                                    }
                                    Spacer(Modifier.height(5.dp))
                                    Text(
                                        "Opcional. Escribe 0 si toda la operación queda a crédito.",
                                        modifier = Modifier.fillMaxWidth().padding(horizontal = 4.dp),
                                        color = Muted,
                                        fontSize = 12.sp,
                                        lineHeight = 17.sp
                                    )
                                    val paymentPreview = initialPaymentBaseCents ?: 0L
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.SpaceBetween
                                    ) {
                                        Text("Abonar ahora", color = Muted, fontSize = 12.sp)
                                        Text(money(paymentPreview), color = Color.White, fontWeight = FontWeight.SemiBold)
                                    }
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.SpaceBetween
                                    ) {
                                        Text("Saldo pendiente", color = Gold, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                                        Text(
                                            money((if (isSale) totalPreview else baseTotalPreview) - paymentPreview),
                                            color = Gold,
                                            fontWeight = FontWeight.ExtraBold
                                        )
                                    }
                                    PaymentMethodSelector(
                                        value = initialPaymentMethod,
                                        onValueChange = {
                                            initialPaymentMethod = it
                                            if (it != "Transferencia") initialPaymentRateText = ""
                                        },
                                        label = "Método del abono"
                                    )
                                    Field("Vencimiento obligatorio (AAAA-MM-DD)", due, { due = it })
                                    Text("Obligatorio para toda venta o compra a crédito que deje saldo pendiente.", color = Muted, fontSize = 11.sp)
                                } else {
                                    Text("Total a pagar ahora: " + money(if (isSale) totalPreview else baseTotalPreview), color = Color.White, fontWeight = FontWeight.Bold)
                                    Box {
                                        OutlinedButton(onClick = { paymentMethodExpanded = true }, modifier = Modifier.fillMaxWidth(), shape = RoundedCornerShape(14.dp), colors = ButtonDefaults.outlinedButtonColors(contentColor = Blue)) { Text("Método de pago: $initialPaymentMethod", maxLines = 2, softWrap = true, textAlign = androidx.compose.ui.text.style.TextAlign.Center, overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis) }
                                        DropdownMenu(expanded = paymentMethodExpanded, onDismissRequest = { paymentMethodExpanded = false }) {
                                            listOf("Efectivo", "Transferencia").forEach { method ->
                                                DropdownMenuItem(text = { Text(method) }, onClick = { initialPaymentMethod = method; paymentMethodExpanded = false })
                                            }
                                        }
                                    }
                                }
                            }
                            if (initialPaymentMethod == "Transferencia") {
                                val selectedBankAccount = availableBankAccounts.firstOrNull { it.id == selectedBankAccountId && it.active }
                                Box {
                                    OutlinedButton(onClick = { bankAccountExpanded = true }, enabled = availableBankAccounts.any { it.active },
                                        modifier = Modifier.fillMaxWidth(), shape = RoundedCornerShape(14.dp),
                                        colors = ButtonDefaults.outlinedButtonColors(contentColor = Blue)) {
                                        Text(selectedBankAccount?.let { "Cuenta bancaria: ${it.bankName} · ${it.accountName} · ${it.currency}" }
                                            ?: "Seleccionar cuenta bancaria *", maxLines = 2, softWrap = true,
                                            textAlign = androidx.compose.ui.text.style.TextAlign.Center)
                                    }
                                    DropdownMenu(expanded = bankAccountExpanded, onDismissRequest = { bankAccountExpanded = false }) {
                                        availableBankAccounts.filter { it.active }.forEach { account ->
                                            DropdownMenuItem(text = { Text("${account.bankName} · ${account.accountName} · ${account.currency}") },
                                                onClick = {
                                                    if (selectedBankAccountId != account.id) initialPaymentRateText = ""
                                                    selectedBankAccountId = account.id
                                                    bankAccountExpanded = false
                                                })
                                        }
                                    }
                                }
                                if (availableBankAccounts.none { it.active }) Text("Registra primero una cuenta bancaria activa en Flujo de efectivo.", color = Gold, fontSize = 12.sp)
                            } else selectedBankAccountId = ""
                            val creditDueDateError = if (creditMode && !occasionalSale) {
                                when {
                                    due.isBlank() -> "La fecha de vencimiento es obligatoria para registrar a crédito."
                                    runCatching { LocalDate.parse(due) }.isFailure -> "Fecha de vencimiento inválida; usa AAAA-MM-DD."
                                    else -> null
                                }
                            } else null
                            if (creditDueDateError != null) Text(creditDueDateError, color = Red, fontSize = 12.sp, lineHeight = 17.sp)
                            if (invalidServicePriceDraft) Text("Corrige el precio de cada servicio: debe ser un importe válido mayor que cero y coincidir con el total mostrado.", color = Red, fontSize = 12.sp, lineHeight = 17.sp)
                            if (initialPaymentError != null) Text(initialPaymentError, color = Red, fontSize = 12.sp, lineHeight = 17.sp)
                            if (error != null) Text(error!!, color = Red, fontSize = 13.sp, lineHeight = 18.sp)
                            Button(enabled = cart.isNotEmpty() && !busy && !invalidServicePriceDraft && initialPaymentError == null && (isSale || purchaseCurrencyCode == BusinessCurrency.code || purchaseRatePreview != null) && creditDueDateError == null && (initialPaymentMethod != "Transferencia" || (creditMode && !occasionalSale && runCatching { cents(initialPayment) }.getOrDefault(0L) <= 0L) || availableBankAccounts.any { it.active && it.id == selectedBankAccountId }), onClick = {
                                busy = true; error = null
                                scope.launch {
                                    var uiStage = "PARSE_DISCOUNT"
                                    try {
                                    require(!hasInvalidServicePriceDraft(cart, servicePriceDrafts)) { "Corrige los precios inválidos de los servicios antes de guardar." }
                                    val off = cents(discount); require(off <= subtotal) { "El descuento supera el subtotal." }
                                    uiStage = "PARSE_DELIVERY"
                                    val deliveryAmount = if (isSale && deliveryEnabled) cents(delivery) else 0L
                                    require(deliveryAmount >= 0L) { "El cargo de delivery no puede ser negativo." }
                                    uiStage = "CALCULATE_TOTAL"
                                    val total = Math.addExact(subtotal - off, deliveryAmount)
                                    uiStage = "PARSE_INITIAL_PAYMENT"
                                    val initial = when {
                                        occasionalSale -> total
                                        !creditMode -> if (isSale) total else baseTotalPreview
                                        else -> initialPaymentBaseCents
                                            ?: throw IllegalArgumentException("Indica un abono válido y su tasa de conversión.")
                                    }
                                    require(initial <= if (isSale) total else baseTotalPreview) { "El abono inicial supera el total contabilizado en la moneda base." }
                                    uiStage = "VALIDATE_CREDIT_CUSTOMER"
                                    require(!creditMode || partyId.isNotBlank()) {
                                        if (isSale) "Selecciona un cliente registrado para vender a crédito."
                                        else "Selecciona un proveedor registrado para comprar a crédito."
                                    }
                                    uiStage = "VALIDATE_DUE_DATE"
                                    require((occasionalSale || !creditMode) || due.isNotBlank()) { "Indica la fecha de vencimiento para registrar a crédito." }
                                     require((occasionalSale || !creditMode) || runCatching { LocalDate.parse(due) }.isSuccess) { "Fecha inválida; usa AAAA-MM-DD." }
                                    uiStage = "PREPARE_PAYMENT"
                                    val paymentToSave = BigDecimal.valueOf(initial, 2).toPlainString()
                                    uiStage = "DAO_CREATE_SALE_OR_PURCHASE"
                                    val sourceTotalMinorUnits = Math.subtractExact(subtotal, off)
                                    val savedCart = if (isSale || purchaseCurrencyCode == BusinessCurrency.code) cart else cart.map { line ->
                                        val convertedUnitCost = convertPurchaseAmountToBase(line.unitPriceCents)
                                        line.copy(unitPriceCents = convertedUnitCost)
                                    }
                                    val baseDiscount = if (isSale || purchaseCurrencyCode == BusinessCurrency.code) off else convertPurchaseAmountToBase(off)
                                    val baseInitial = initial
                                    val baseDiscountText = BigDecimal.valueOf(baseDiscount, 2).toPlainString()
                                    val basePaymentText = BigDecimal.valueOf(baseInitial, 2).toPlainString()
                                    save(
                                        operationId, partyId.ifBlank { null }, savedCart, baseDiscountText,
                                        if (isSale && deliveryEnabled) delivery else "0", basePaymentText,
                                        if (creditMode && !occasionalSale) due.ifBlank { null } else null,
                                        initialPaymentMethod,
                                        selectedBankAccountId.takeIf { initialPaymentMethod == "Transferencia" },
                                        transactionCurrencyCode,
                                        purchaseRateText.takeIf { !isSale && purchaseCurrencyCode != BusinessCurrency.code },
                                        sourceTotalMinorUnits,
                                        initialPaymentCurrencyCode,
                                        initialPaymentOriginal?.minorUnits,
                                        initialPaymentRateTextForSave.takeIf { initialPaymentCurrencyCode != BusinessCurrency.code }
                                    )
                                    if (isSale) recentlySold = withContext(Dispatchers.IO) { runCatching { dao.recentlySoldProducts(8) }.getOrDefault(recentlySold) }
                                    uiStage = "RESET_FORM"
                                    cart = emptyList(); servicePriceDrafts = emptyMap(); mobileCartExpanded = false; partyId = ""; productId = ""; qtyText = "1"; priceText = ""; purchaseRateText = ""; purchaseCurrencyCode = BusinessCurrency.code
                                    discount = "0"; discountExpanded = false; saleOptionsExpanded = false; delivery = "0"; deliveryEnabled = false; initialPayment = "0"; initialPaymentRateText = ""; initialPaymentMethod = "Efectivo"; selectedBankAccountId = ""; creditMode = false; due = ""
                                    operationId = UUID.randomUUID().toString()
                                } catch (e: CancellationException) {
                                    throw e
                                } catch (cancelled: kotlinx.coroutines.CancellationException) { throw cancelled }
                    catch (e: Exception) {
                                    val causes = generateSequence(e as Throwable?) { it.cause }.toList()
                                    // Room/coroutine boundaries may wrap DAO exceptions. Search the full
                                    // cause chain so the actionable transaction stage is not lost.
                                    val purchaseFailure = causes.filterIsInstance<PurchaseSaveException>().firstOrNull()
                                    val saleFailure = causes.filterIsInstance<SaleSaveException>().firstOrNull()
                                    val transactionFailure = purchaseFailure ?: saleFailure
                                    val root = transactionFailure?.cause ?: causes.last()
                                    val stage = purchaseFailure?.stage ?: saleFailure?.stage ?: uiStage
                                    // Keep diagnostics limited to operation metadata; never log exception
                                    // messages or stack traces that may expose internal or business data.
                                    Log.e(
                                        "PrimordiaSynTransaction",
                                        "Transaction save failed; type=${if (saleFailure != null) "SALE" else "PURCHASE"}; stage=$stage; exception=${e::class.java.name}; root=${root::class.java.name}; operationId=$operationId"
                                    )
                                    error = when {
                                        saleFailure != null ->
                                            "No se pudo guardar la venta. Verifica los datos e inténtalo de nuevo."
                                        purchaseFailure != null ->
                                            "No se pudo guardar la compra. Verifica los datos e inténtalo de nuevo."
                                        else -> "No se pudo guardar la operación. Inténtalo de nuevo."
                                    }
                                } finally { busy = false } }
                            }, modifier = Modifier.fillMaxWidth().heightIn(min = 54.dp), shape = RoundedCornerShape(16.dp), colors = ButtonDefaults.buttonColors(containerColor = Blue), contentPadding = PaddingValues(horizontal = 12.dp, vertical = 10.dp)) { Text(if (busy) "Procesando…" else if (isSale) "Completar venta · ${displayMoney(totalPreview)}" else "Guardar compra · ${displayMoney(totalPreview)}", fontWeight = FontWeight.ExtraBold, fontSize = 15.sp, maxLines = 2, softWrap = true, textAlign = androidx.compose.ui.text.style.TextAlign.Center, overflow = TextOverflow.Ellipsis) }
                }
                }
            }
        }
    }
}
@Composable
private fun PaymentMethodSelector(
    value: String,
    onValueChange: (String) -> Unit,
    label: String = "Forma de pago"
) {
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Text(label, color = Muted, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            FilterChip(
                selected = value == "Efectivo",
                onClick = { onValueChange("Efectivo") },
                label = { Text("Efectivo") },
                leadingIcon = { Icon(Icons.Filled.Payments, contentDescription = null, modifier = Modifier.size(18.dp)) },
                modifier = Modifier.weight(1f),
                colors = FilterChipDefaults.filterChipColors(selectedContainerColor = Blue.copy(alpha = 0.24f), selectedLabelColor = Color.White, labelColor = Muted)
            )
            FilterChip(
                selected = value == "Transferencia",
                onClick = { onValueChange("Transferencia") },
                label = { Text("Transferencia") },
                leadingIcon = { Icon(Icons.Filled.AccountBalance, contentDescription = null, modifier = Modifier.size(18.dp)) },
                modifier = Modifier.weight(1f),
                colors = FilterChipDefaults.filterChipColors(selectedContainerColor = Blue.copy(alpha = 0.24f), selectedLabelColor = Color.White, labelColor = Muted)
            )
        }
    }
}
@Composable
private fun StockAdjustmentEditor(products: List<ProductEntity>, dao: GestionProDao, save: suspend (String, Long, String, String) -> Unit) {
    var operationId by rememberSaveable { mutableStateOf(UUID.randomUUID().toString()) }
    var selectedId by rememberSaveable { mutableStateOf("") }
    var expanded by remember { mutableStateOf(false) }
    var editorExpanded by rememberSaveable { mutableStateOf(false) }
    var increase by rememberSaveable { mutableStateOf(true) }
    var amount by rememberSaveable { mutableStateOf("") }
    var reason by rememberSaveable { mutableStateOf("") }
    var busy by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    val scope = rememberCoroutineScope()
    val selected = products.firstOrNull { it.id == selectedId }
    BarcodeScanButton(
        products = products,
        dao = dao,
        onProductFound = {
            selectedId = it.id
            expanded = false
            error = null
            editorExpanded = true
        },
        onUnknownCode = { error = "No existe un producto activo con el código $it." }
    )
    CollapsibleEditorCard("Ajustar inventario", "Usa esto para corregir existencias iniciales, pérdidas o diferencias de conteo. También puedes escanear el producto. Las compras y ventas actualizan el stock automáticamente.", editorExpanded, { editorExpanded = it }) {
        Box {
            OutlinedButton(onClick = { expanded = true }, modifier = Modifier.fillMaxWidth(), enabled = products.isNotEmpty(), shape = RoundedCornerShape(14.dp), colors = ButtonDefaults.outlinedButtonColors(contentColor = Blue)) {
                Text(selected?.let { "${it.name} · Stock: ${quantity(it.stockMilliUnits)}" } ?: if (products.isEmpty()) "Registra primero un producto" else "Elegir producto", maxLines = 2, softWrap = true, textAlign = androidx.compose.ui.text.style.TextAlign.Center)
            }
            DropdownMenu(expanded = expanded, onDismissRequest = { expanded = false }) {
                products.forEach { product ->
                    DropdownMenuItem(text = { Text(product.name + "\nExistencia: " + quantity(product.stockMilliUnits), maxLines = 2, softWrap = true, textAlign = androidx.compose.ui.text.style.TextAlign.Center, overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis) }, onClick = { selectedId = product.id; expanded = false })
                }
            }
        }
        FlowRow(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            FilterChip(selected = increase, onClick = { increase = true }, label = { Text("Sumar stock") }, shape = RoundedCornerShape(12.dp), colors = FilterChipDefaults.filterChipColors(selectedContainerColor = Color(0xFF123B50), selectedLabelColor = Color.White, labelColor = Muted))
            FilterChip(selected = !increase, onClick = { increase = false }, label = { Text("Restar stock") }, shape = RoundedCornerShape(12.dp), colors = FilterChipDefaults.filterChipColors(selectedContainerColor = Color(0xFF123B50), selectedLabelColor = Color.White, labelColor = Muted))
        }
        Field(if (increase) "Unidades que vas a sumar *" else "Unidades que vas a restar *", amount, { amount = it }, KeyboardType.Decimal)
        Field("Motivo (ej. conteo, daño o pérdida) *", reason, { reason = it })
        if (error != null) Text(error!!, color = Red, fontSize = 13.sp, lineHeight = 18.sp)
        Button(enabled = selected != null && amount.isNotBlank() && reason.isNotBlank() && !busy, onClick = {
            busy = true
            error = null
            scope.launch {
                try {
                    val value = BigDecimal(amount.trim().replace(",", ".")).setScale(3, RoundingMode.HALF_UP).movePointRight(3).longValueExact()
                    require(value > 0L) { "La cantidad debe ser mayor que cero." }
                    save(selectedId, if (increase) value else -value, reason.trim(), operationId)
                    operationId = UUID.randomUUID().toString()
                    amount = ""
                    reason = ""
                    editorExpanded = false
                } catch (cancelled: kotlinx.coroutines.CancellationException) { throw cancelled }
catch (e: Exception) { error = e.message ?: "No se pudo ajustar el inventario." }
                finally { busy = false }
            }
        }, modifier = Modifier.fillMaxWidth(), shape = RoundedCornerShape(14.dp), colors = ButtonDefaults.buttonColors(containerColor = Blue, contentColor = Navy)) { Text(if (busy) "Aplicando…" else "Aplicar cambio de stock", fontWeight = FontWeight.Bold) }
    }
}
@Composable
private fun ProductEditDialog(product: ProductEntity, onDismiss: () -> Unit, onSave: (String, String, String, String, String, String, String) -> Unit) {
    var sku by rememberSaveable(product.id) { mutableStateOf(product.sku) }
    var name by rememberSaveable(product.id) { mutableStateOf(product.name) }
    var description by rememberSaveable(product.id) { mutableStateOf(product.description) }
    var cost by rememberSaveable(product.id) { mutableStateOf(BigDecimal.valueOf(product.costCents, 2).toPlainString()) }
    var price by rememberSaveable(product.id) { mutableStateOf(BigDecimal.valueOf(product.priceCents, 2).toPlainString()) }
    var leadTimeDays by rememberSaveable(product.id) { mutableStateOf(product.leadTimeDays.toString()) }
    var safetyStockDays by rememberSaveable(product.id) { mutableStateOf(product.safetyStockDays.toString()) }
    AlertDialog(
        shape = RoundedCornerShape(22.dp),
        containerColor = Color(0xFF101D3A),
        titleContentColor = Color.White,
        textContentColor = Color(0xFFC2D5EE),
        onDismissRequest = onDismiss,
        title = { Text("Editar producto", maxLines = 1, softWrap = false, overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis) },
        text = {
            Column(
                Modifier.fillMaxWidth().heightIn(max = (LocalConfiguration.current.screenHeightDp * 0.42f).coerceIn(180f, 520f).dp).verticalScroll(androidx.compose.foundation.rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                DialogField(sku, { sku = it }, "Código SKU / código de barras")
                Text("Puedes colocar aquí el código impreso del producto. El lector busca una coincidencia exacta con este código.", color = Muted, fontSize = 12.sp)
                DialogField(name, { name = it }, "Nombre")
                DialogField(description, { description = it }, "Descripción", singleLine = false, minLines = 2)
                DialogField(cost, { cost = it }, "Costo (${BusinessCurrency.symbol()})", KeyboardType.Decimal)
                DialogField(price, { price = it }, "Precio (${BusinessCurrency.symbol()})", KeyboardType.Decimal)
                DialogField(leadTimeDays, { leadTimeDays = it }, "Plazo de entrega (días)", KeyboardType.Number)
                DialogField(safetyStockDays, { safetyStockDays = it }, "Días de seguridad", KeyboardType.Number)
            }
        },
        confirmButton = { TextButton(onClick = { onSave(sku.trim(), name.trim(), description, cost, price, leadTimeDays, safetyStockDays) }, enabled = sku.isNotBlank() && name.isNotBlank() && (leadTimeDays.toIntOrNull()?.let { it in 1..365 } == true) && (safetyStockDays.toIntOrNull()?.let { it in 0..365 } == true), colors = ButtonDefaults.textButtonColors(contentColor = Color(0xFF08DFFF), disabledContentColor = Muted)) { Text("Guardar", fontWeight = FontWeight.Bold) } },
        dismissButton = { TextButton(onClick = onDismiss, colors = ButtonDefaults.textButtonColors(contentColor = Color(0xFF9FB4D2))) { Text("Cancelar") } }
    )
}

@Composable
private fun CustomerEditDialog(customer: CustomerEntity, onDismiss: () -> Unit, onSave: (String, String, String, String, String, String) -> Unit) {
    var name by rememberSaveable(customer.id) { mutableStateOf(customer.name) }
    var document by rememberSaveable(customer.id) { mutableStateOf(customer.document.orEmpty()) }
    var phone by rememberSaveable(customer.id) { mutableStateOf(customer.phone) }
    var address by rememberSaveable(customer.id) { mutableStateOf(customer.address) }
    var openingBalance by rememberSaveable(customer.id) { mutableStateOf(BigDecimal(customer.openingBalanceCents).movePointLeft(2).toPlainString()) }
    var openingBalanceDate by rememberSaveable(customer.id) { mutableStateOf(customer.openingBalanceAt?.take(10) ?: LocalDate.now().toString()) }
    AlertDialog(
        shape = RoundedCornerShape(22.dp),
        containerColor = Color(0xFF101D3A),
        titleContentColor = Color.White,
        textContentColor = Color(0xFFC2D5EE),
        onDismissRequest = onDismiss,
        title = { Text("Editar cliente", maxLines = 1, softWrap = false, overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis) },
        text = {
            Column(Modifier.fillMaxWidth().heightIn(max = (LocalConfiguration.current.screenHeightDp * 0.42f).coerceIn(180f, 520f).dp).verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                DialogField(name, { name = it }, "Nombre")
                DialogField(document, { document = it }, "Documento")
                DialogField(phone, { phone = it }, "Teléfono", KeyboardType.Phone)
                DialogField(address, { address = it }, "Dirección", singleLine = false)
                DialogField(openingBalance, { openingBalance = it }, "Saldo inicial pendiente (${BusinessCurrency.symbol()})", KeyboardType.Decimal)
                DialogField(openingBalanceDate, { openingBalanceDate = it }, "Fecha del saldo inicial (AAAA-MM-DD)")
                Text("Registra aquí únicamente la deuda que existía antes de comenzar a usar PrimordiaSyn. Los pagos y movimientos posteriores se conservan.", color = Muted, fontSize = 13.sp, lineHeight = 19.sp)
            }
        },
        confirmButton = { TextButton(onClick = { onSave(name.trim(), document.trim(), phone.trim(), address.trim(), openingBalance, openingBalanceDate) }, enabled = name.isNotBlank(), colors = ButtonDefaults.textButtonColors(contentColor = Color(0xFF08DFFF), disabledContentColor = Muted)) { Text("Guardar", fontWeight = FontWeight.Bold) } },
        dismissButton = { TextButton(onClick = onDismiss, colors = ButtonDefaults.textButtonColors(contentColor = Color(0xFF9FB4D2))) { Text("Cancelar") } }
    )
}

@Composable
private fun SupplierEditDialog(supplier: SupplierEntity, onDismiss: () -> Unit, onSave: (String, String, String, String, String, String) -> Unit) {
    var name by rememberSaveable(supplier.id) { mutableStateOf(supplier.name) }
    var document by rememberSaveable(supplier.id) { mutableStateOf(supplier.document.orEmpty()) }
    var phone by rememberSaveable(supplier.id) { mutableStateOf(supplier.phone) }
    var address by rememberSaveable(supplier.id) { mutableStateOf(supplier.address) }
    var openingBalance by rememberSaveable(supplier.id) { mutableStateOf(BigDecimal(supplier.openingBalanceCents).movePointLeft(2).toPlainString()) }
    var openingBalanceDate by rememberSaveable(supplier.id) { mutableStateOf(supplier.openingBalanceAt?.take(10) ?: LocalDate.now().toString()) }
    AlertDialog(
        shape = RoundedCornerShape(22.dp),
        containerColor = Color(0xFF101D3A),
        titleContentColor = Color.White,
        textContentColor = Color(0xFFC2D5EE),
        onDismissRequest = onDismiss,
        title = { Text("Editar proveedor", maxLines = 1, softWrap = false, overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis) },
        text = {
            Column(Modifier.fillMaxWidth().heightIn(max = (LocalConfiguration.current.screenHeightDp * 0.42f).coerceIn(180f, 520f).dp).verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                DialogField(name, { name = it }, "Nombre o razón social")
                DialogField(document, { document = it }, "Documento (opcional)")
                DialogField(phone, { phone = it }, "Teléfono", KeyboardType.Phone)
                DialogField(address, { address = it }, "Dirección", singleLine = false)
                DialogField(openingBalance, { openingBalance = it }, "Saldo inicial pendiente (${BusinessCurrency.symbol()})", KeyboardType.Decimal)
                DialogField(openingBalanceDate, { openingBalanceDate = it }, "Fecha del saldo inicial (AAAA-MM-DD)")
                Text("Registra aquí únicamente la deuda que existía antes de comenzar a usar PrimordiaSyn. Los pagos y movimientos posteriores se conservan.", color = Muted, fontSize = 13.sp, lineHeight = 19.sp)
            }
        },
        confirmButton = { TextButton(onClick = { onSave(name.trim(), document.trim(), phone.trim(), address.trim(), openingBalance, openingBalanceDate) }, enabled = name.isNotBlank(), colors = ButtonDefaults.textButtonColors(contentColor = Color(0xFF08DFFF), disabledContentColor = Muted)) { Text("Guardar", fontWeight = FontWeight.Bold) } },
        dismissButton = { TextButton(onClick = onDismiss, colors = ButtonDefaults.textButtonColors(contentColor = Color(0xFF9FB4D2))) { Text("Cancelar") } }
    )
}

@Composable
private fun CustomerEditor(save: suspend (String, String, String, String, String, String) -> Unit) {
    var name by rememberSaveable { mutableStateOf("") }
    var doc by rememberSaveable { mutableStateOf("") }
    var phone by rememberSaveable { mutableStateOf("") }
    var address by rememberSaveable { mutableStateOf("") }
    var openingBalance by rememberSaveable { mutableStateOf("") }
    var openingBalanceDate by rememberSaveable { mutableStateOf(LocalDate.now().toString()) }
    var formExpanded by rememberSaveable { mutableStateOf(false) }
    var busy by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    val scope = rememberCoroutineScope()
    CollapsibleEditorCard("Registrar cliente", "Añade un cliente cuando lo necesites. Documento, teléfono, dirección y saldo inicial siguen disponibles como datos opcionales.", formExpanded, { formExpanded = it }) {
        Field("Nombre completo *", name, { name = it })
        Field("Documento (opcional)", doc, { doc = it })
        Field("Teléfono", phone, { phone = it }, KeyboardType.Phone)
        Field("Dirección", address, { address = it })
        Field("Saldo inicial pendiente (${BusinessCurrency.symbol()} · opcional)", openingBalance, { openingBalance = it }, KeyboardType.Decimal)
        Field("Fecha del saldo inicial (AAAA-MM-DD)", openingBalanceDate, { openingBalanceDate = it })
        Text("Solo registra la deuda que ya existía antes de usar PrimordiaSyn. Si no hay deuda anterior, deja el importe en cero.", color = Muted, fontSize = 13.sp, lineHeight = 19.sp)
        if (error != null) Text(error!!, color = Red, fontSize = 13.sp, lineHeight = 18.sp)
        Button(enabled = name.isNotBlank() && !busy, onClick = {
            busy = true; error = null
            scope.launch {
                try {
                    save(name, doc, phone, address, openingBalance, openingBalanceDate)
                    name = ""; doc = ""; phone = ""; address = ""; openingBalance = ""; openingBalanceDate = LocalDate.now().toString(); formExpanded = false
                } catch (cancelled: kotlinx.coroutines.CancellationException) { throw cancelled }
catch (e: Exception) { error = e.message ?: "No se pudo guardar el cliente." }
                finally { busy = false }
            }
        }, modifier = Modifier.fillMaxWidth(), shape = RoundedCornerShape(14.dp), colors = ButtonDefaults.buttonColors(containerColor = Blue, contentColor = Navy)) { Text(if (busy) "Guardando…" else "Guardar cliente", fontWeight = FontWeight.Bold) }
    }
}

@Composable
private fun ProductEditor(
    suppliers: List<SupplierEntity>,
    products: List<ProductEntity>,
    onExternalPickerStarted: () -> Unit,
    onExternalPickerFinished: () -> Unit,
    save: suspend (String, List<String>, String, String, String, String, String, String, String, Uri?, String?) -> Unit
) {
    var sku by rememberSaveable { mutableStateOf(generateUniqueProductSku(products)) }
    var additionalBarcodes by rememberSaveable { mutableStateOf(listOf<String>()) }
    var newBarcode by rememberSaveable { mutableStateOf("") }
    var name by rememberSaveable { mutableStateOf("") }
    var description by rememberSaveable { mutableStateOf("") }
    var cost by rememberSaveable { mutableStateOf("0.00") }
    var price by rememberSaveable { mutableStateOf("0.00") }
    var stock by rememberSaveable { mutableStateOf("0") }
    var leadTimeDays by rememberSaveable { mutableStateOf("7") }
    var safetyStockDays by rememberSaveable { mutableStateOf("7") }
    var formError by remember { mutableStateOf<String?>(null) }
    var selectedSupplierId by rememberSaveable { mutableStateOf<String?>(null) }
    var supplierMenuExpanded by remember { mutableStateOf(false) }
    // Uri is Parcelable, so rememberSaveable preserves the selected image and camera
    // destination when Android recreates this editor while an external picker is open.
    var imageUri by rememberSaveable { mutableStateOf<Uri?>(null) }
    var cameraUri by rememberSaveable { mutableStateOf<Uri?>(null) }
    var cameraFileName by rememberSaveable { mutableStateOf<String?>(null) }
    var busy by remember { mutableStateOf(false) }
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val duplicateSku = findProductWithSku(products, sku)
    val imagePicker = rememberLauncherForActivityResult(ActivityResultContracts.GetContent()) { uri ->
        onExternalPickerFinished()
        // A cancelled gallery picker must not discard the current selection or
        // an in-progress camera capture.
        if (uri != null) {
            imageUri?.let { ProductPhotoSharing.deleteTemporaryCapture(context, it) }
            cameraFileName?.let { File(File(context.filesDir, "product_images"), it).delete() }
            cameraFileName = null
            cameraUri = null
            imageUri = uri
        }
    }
    val cameraLauncher = rememberLauncherForActivityResult(ActivityResultContracts.TakePicture()) { success ->
        onExternalPickerFinished()
        val completedUri = cameraUri
        if (success && completedUri != null) {
            if (imageUri != completedUri) {
                imageUri?.let { ProductPhotoSharing.deleteTemporaryCapture(context, it) }
            }
            imageUri = completedUri
        } else {
            // Keep the previously selected image if the camera was cancelled.
            cameraFileName?.let { File(File(context.filesDir, "product_images"), it).delete() }
        }
        cameraFileName = null
        cameraUri = null
    }
    EditorCard("Registrar producto") {
        Column(
            modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp))
                .background(
                    Brush.linearGradient(
                        colors = listOf(Color(0xFF123B62), Color(0xFF182A50), Color(0xFF12434A))
                    )
                )
                .border(1.dp, Color(0xFF42CFFF).copy(alpha = 0.42f), RoundedCornerShape(16.dp))
                .padding(horizontal = 16.dp, vertical = 13.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(9.dp)) {
                Icon(Icons.Filled.Inventory2, contentDescription = null, tint = Color(0xFF8DE5FF))
                Text("Ficha del producto", color = Color.White, fontSize = 16.sp, fontWeight = FontWeight.ExtraBold)
            }
            Text(
                "Identificación, códigos, costos y existencias en una sola ficha.",
                color = Color(0xFFD2EAF7), fontSize = 12.sp, lineHeight = 17.sp
            )
        }
        OutlinedTextField(
            value = sku,
            onValueChange = { sku = it.take(100); formError = null },
            label = { Text("SKU interno automático (editable) *", maxLines = 2, softWrap = true, overflow = TextOverflow.Ellipsis) },
            placeholder = { Text("Se genera automáticamente; puedes cambiarlo") },
            singleLine = true,
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(14.dp),
            trailingIcon = {
                IconButton(onClick = {
                    formError = null
                    onExternalPickerStarted()
                    try {
                        GmsBarcodeScanning.getClient(context).startScan()
                            .addOnSuccessListener { barcode ->
                                val code = barcode.rawValue?.trim().orEmpty()
                                if (code.isBlank()) {
                                    formError = "No se pudo leer el código. Intenta nuevamente o escríbelo manualmente."
                                } else {
                                    val existing = findProductWithSku(products, code)
                                    if (existing != null) {
                                        formError = "Ese código ya está asignado a «${existing.name}». No se creó otro producto."
                                    } else {
                                        sku = code
                                        formError = null
                                    }
                                }
                            }
                            .addOnCanceledListener { }
                            .addOnFailureListener { scanFailure ->
                                formError = scanFailure.localizedMessage
                                    ?: "No se pudo iniciar el lector. Comprueba Google Play Services."
                            }
                            .addOnCompleteListener { onExternalPickerFinished() }
                    } catch (cancelled: kotlinx.coroutines.CancellationException) {
                        onExternalPickerFinished()
                        throw cancelled
                    } catch (error: Exception) {
                        onExternalPickerFinished()
                        formError = error.localizedMessage
                            ?: "No se pudo abrir el escáner. Puedes escribir el código manualmente."
                    }
                }) {
                    Icon(Icons.Filled.QrCodeScanner, contentDescription = "Escanear código de barras")
                }
            }
        )
        Text(
            "Este SKU se genera automáticamente y puedes editarlo. Si el producto tiene un código de barras impreso, escanéalo aquí para usarlo como SKU; también puedes añadir otros códigos abajo.",
            color = Muted,
            fontSize = 12.sp,
            lineHeight = 17.sp
        )
        OutlinedTextField(
            value = newBarcode,
            onValueChange = { newBarcode = it.take(100); formError = null },
            label = { Text("Otro código de barras del mismo producto", maxLines = 2, softWrap = true, overflow = TextOverflow.Ellipsis) },
            placeholder = { Text("Código adicional de la misma presentación") },
            singleLine = true,
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(14.dp)
        )
        OutlinedButton(
            onClick = {
                formError = null
                onExternalPickerStarted()
                try {
                    GmsBarcodeScanning.getClient(context).startScan()
                        .addOnSuccessListener { barcode ->
                            val code = barcode.rawValue?.trim().orEmpty()
                            if (code.isBlank()) {
                                formError = "No se pudo leer el código adicional."
                            } else if (code.equals(sku.trim(), true) || additionalBarcodes.any { it.equals(code, true) }) {
                                formError = "Ese código ya está asociado a este producto."
                            } else {
                                newBarcode = code
                            }
                        }
                        .addOnCanceledListener { }
                        .addOnFailureListener { failure ->
                            formError = failure.localizedMessage ?: "No se pudo iniciar el escáner."
                        }
                        .addOnCompleteListener { onExternalPickerFinished() }
                } catch (cancelled: kotlinx.coroutines.CancellationException) {
                    onExternalPickerFinished()
                    throw cancelled
                } catch (failure: Exception) {
                    onExternalPickerFinished()
                    formError = failure.localizedMessage ?: "No se pudo abrir el escáner."
                }
            },
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(12.dp)
        ) {
            Icon(Icons.Filled.QrCodeScanner, contentDescription = null)
            Spacer(Modifier.width(8.dp))
            Text("Escanear otro código")
        }
        OutlinedButton(
            onClick = {
                val code = newBarcode.trim()
                val repeated = code.equals(sku.trim(), true) || additionalBarcodes.any { it.equals(code, true) }
                if (code.isBlank()) {
                    formError = "Escribe o escanea un código adicional."
                } else if (repeated) {
                    formError = "Ese código ya está agregado a este producto."
                } else {
                    additionalBarcodes = additionalBarcodes + code
                    newBarcode = ""
                    formError = null
                }
            },
            enabled = newBarcode.isNotBlank(),
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(12.dp)
        ) { Text("Agregar código adicional") }
        if (additionalBarcodes.isNotEmpty()) {
            Text("Códigos asociados a este mismo inventario:", color = Muted, fontSize = 12.sp)
            additionalBarcodes.forEach { code ->
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    Text(code, modifier = Modifier.weight(1f), color = Color.White, fontSize = 13.sp)
                    TextButton(onClick = { additionalBarcodes = additionalBarcodes.filterNot { it == code } }) {
                        Text("Quitar", color = Red)
                    }
                }
            }
        }
        if (duplicateSku != null) {
            Text("Este código ya pertenece a «${duplicateSku.name}». Usa el producto existente.", color = Red, fontSize = 12.sp)
        }
        Field("Nombre del producto *", name, { name = it })
        OutlinedTextField(
            value = description,
            onValueChange = { description = it },
            label = { Text("Descripción del producto") },
            placeholder = { Text("Características, tamaño, color, presentación…") },
            minLines = 3,
            modifier = Modifier.fillMaxWidth()
        )
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
            OutlinedButton(onClick = {
                onExternalPickerStarted()
                try {
                    imagePicker.launch("image/*")
                } catch (cancelled: kotlinx.coroutines.CancellationException) { throw cancelled }
catch (error: Exception) {
                    onExternalPickerFinished()
                    formError = error.message ?: "No se pudo abrir el selector de imágenes."
                }
            }, modifier = Modifier.weight(1f), shape = RoundedCornerShape(14.dp), colors = ButtonDefaults.outlinedButtonColors(contentColor = Blue)) {
                Text("Elegir imagen", maxLines = 1, softWrap = false, overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis)
            }
            OutlinedButton(onClick = {
                val directory = File(context.filesDir, "product_images")
                check(directory.exists() || directory.mkdirs()) { "No se pudo preparar la cámara." }
                // Keep the previous image until a new camera capture succeeds.
                val file = File(directory, "capture-${UUID.randomUUID()}.jpg")
                val uri = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", file)
                cameraFileName = file.name
                cameraUri = uri
                onExternalPickerStarted()
                try {
                    cameraLauncher.launch(uri)
                } catch (cancelled: kotlinx.coroutines.CancellationException) { throw cancelled }
catch (error: Exception) {
                    onExternalPickerFinished()
                    cameraFileName?.let { File(directory, it).delete() }
                    cameraFileName = null
                    cameraUri = null
                    formError = error.message ?: "No se pudo abrir la cámara."
                }
            }, modifier = Modifier.weight(1f), shape = RoundedCornerShape(14.dp), colors = ButtonDefaults.outlinedButtonColors(contentColor = Blue)) {
                Text("Tomar foto", maxLines = 1, softWrap = false, overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis)
            }
        }
        if (imageUri != null) {
            Text("Imagen seleccionada. Se guardará junto al producto.", color = Green, fontSize = 12.sp)
        }
        Field("Costo (${BusinessCurrency.symbol()})", cost, { cost = it }, KeyboardType.Decimal)
        Field("Precio de venta (${BusinessCurrency.symbol()})", price, { price = it }, KeyboardType.Decimal)
        Field("Existencia", stock, { stock = it }, KeyboardType.Decimal)
        Box {
            OutlinedButton(onClick = { supplierMenuExpanded = true }, modifier = Modifier.fillMaxWidth(), shape = RoundedCornerShape(14.dp), colors = ButtonDefaults.outlinedButtonColors(contentColor = Blue)) {
                Text(suppliers.firstOrNull { it.id == selectedSupplierId }?.name ?: "Proveedor: sin asignar", maxLines = 2, softWrap = true, textAlign = androidx.compose.ui.text.style.TextAlign.Center, overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis)
            }
            DropdownMenu(expanded = supplierMenuExpanded, onDismissRequest = { supplierMenuExpanded = false }) {
                DropdownMenuItem(text = { Text("Sin proveedor asignado") }, onClick = { selectedSupplierId = null; supplierMenuExpanded = false })
                suppliers.filter { it.active }.forEach { supplier ->
                    DropdownMenuItem(text = { Text(supplier.name, maxLines = 2, softWrap = true, textAlign = androidx.compose.ui.text.style.TextAlign.Center, overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis) }, onClick = { selectedSupplierId = supplier.id; supplierMenuExpanded = false })
                }
            }
        }
        Text("Selecciona el proveedor habitual o de origen de este producto. Puedes cambiarlo en un registro posterior.", color = Muted, fontSize = 13.sp, lineHeight = 19.sp)
        Field("Plazo de entrega del proveedor (días)", leadTimeDays, { leadTimeDays = it }, KeyboardType.Number)
        Field("Días de inventario de seguridad", safetyStockDays, { safetyStockDays = it }, KeyboardType.Number)
        if (formError != null) Text(formError!!, color = Red, fontSize = 12.sp)
        val leadValid = leadTimeDays.toIntOrNull()?.let { it in 1..365 } == true
        val safetyValid = safetyStockDays.toIntOrNull()?.let { it in 0..365 } == true
        Button(enabled = sku.isNotBlank() && duplicateSku == null && name.isNotBlank() && leadValid && safetyValid && !busy, onClick = {
            busy = true
            formError = null
            scope.launch {
                try {
                    save(sku, additionalBarcodes, name, description, cost, price, stock, leadTimeDays, safetyStockDays, imageUri, selectedSupplierId)
                    sku = generateUniqueProductSku(products); additionalBarcodes = emptyList(); newBarcode = ""; name = ""; description = ""; cost = "0.00"; price = "0.00"; stock = "0"
                    leadTimeDays = "7"; safetyStockDays = "7"; selectedSupplierId = null; imageUri = null
                } catch (cancelled: kotlinx.coroutines.CancellationException) { throw cancelled }
catch (e: Exception) { formError = e.message ?: "No se pudo guardar el producto." }
                finally { busy = false }
            }
        }, modifier = Modifier.fillMaxWidth()) { Text(if (busy) "Guardando…" else "Guardar producto") }
    }
}

@Composable
private fun SupplierEditor(save: suspend (String, String, String, String, String, String) -> Unit) {
    var name by rememberSaveable { mutableStateOf("") }
    var document by rememberSaveable { mutableStateOf("") }
    var phone by rememberSaveable { mutableStateOf("") }
    var address by rememberSaveable { mutableStateOf("") }
    var openingBalance by rememberSaveable { mutableStateOf("") }
    var openingBalanceDate by rememberSaveable { mutableStateOf(LocalDate.now().toString()) }
    var formExpanded by rememberSaveable { mutableStateOf(false) }
    var busy by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    val scope = rememberCoroutineScope()
    CollapsibleEditorCard("Registrar proveedor", "Añade un proveedor cuando lo necesites. Documento, teléfono, dirección y saldo inicial se mantienen disponibles como opciones.", formExpanded, { formExpanded = it }) {
        Field("Nombre o razón social *", name, { name = it })
        Field("Documento (opcional)", document, { document = it })
        Field("Teléfono", phone, { phone = it }, KeyboardType.Phone)
        Field("Dirección", address, { address = it })
        Field("Saldo inicial pendiente (${BusinessCurrency.symbol()} · opcional)", openingBalance, { openingBalance = it }, KeyboardType.Decimal)
        Field("Fecha del saldo inicial (AAAA-MM-DD)", openingBalanceDate, { openingBalanceDate = it })
        Text("Solo registra la deuda que ya existía antes de usar PrimordiaSyn. Si no hay deuda anterior, deja el importe en cero.", color = Muted, fontSize = 13.sp, lineHeight = 19.sp)
        if (error != null) Text(error!!, color = Red, fontSize = 13.sp, lineHeight = 18.sp)
        Button(enabled = name.isNotBlank() && !busy, onClick = {
            busy = true; error = null
            scope.launch {
                try {
                    save(name, document, phone, address, openingBalance, openingBalanceDate)
                    name = ""; document = ""; phone = ""; address = ""; openingBalance = ""; openingBalanceDate = LocalDate.now().toString(); formExpanded = false
                } catch (cancelled: kotlinx.coroutines.CancellationException) { throw cancelled }
catch (e: Exception) { error = e.message ?: "No se pudo guardar." }
                finally { busy = false }
            }
        }, modifier = Modifier.fillMaxWidth(), shape = RoundedCornerShape(14.dp), colors = ButtonDefaults.buttonColors(containerColor = Blue, contentColor = Navy)) { Text(if (busy) "Guardando…" else "Guardar proveedor", fontWeight = FontWeight.Bold) }
    }
}
@Composable
private fun SupplierPaymentEditor(
    purchases: List<PurchaseEntity>,
    suppliers: List<SupplierEntity>,
    bankAccounts: List<BankAccountEntity>,
    save: suspend (String, Long, String, String, String, String?, String, Long, String?) -> Unit
) {
    var purchaseId by rememberSaveable { mutableStateOf("") }
    var operationKey by rememberSaveable { mutableStateOf(UUID.randomUUID().toString()) }
    var expanded by remember { mutableStateOf(false) }
    var amount by rememberSaveable { mutableStateOf("") }
    var note by rememberSaveable { mutableStateOf("") }
    var exchangeRateText by rememberSaveable { mutableStateOf("") }
    var paymentMethod by rememberSaveable { mutableStateOf("Efectivo") }
    var methodExpanded by remember { mutableStateOf(false) }
    var selectedBankAccountId by rememberSaveable { mutableStateOf("") }
    var bankAccountExpanded by remember { mutableStateOf(false) }
    var busy by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    val scope = rememberCoroutineScope()
    EditorCard("Registrar pago a proveedor") {
        Box {
            OutlinedButton(onClick = { expanded = true }, modifier = Modifier.fillMaxWidth(), enabled = purchases.isNotEmpty(), shape = RoundedCornerShape(14.dp), colors = ButtonDefaults.outlinedButtonColors(contentColor = Blue)) {
                val selected = purchases.firstOrNull { it.id == purchaseId }
                if (selected == null) Text("Seleccionar compra pendiente", textAlign = androidx.compose.ui.text.style.TextAlign.Center)
                else {
                    val supplierName = suppliers.firstOrNull { it.id == selected.supplierId }?.name ?: "Proveedor no disponible"
                    Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        Text(supplierName, fontSize = 14.sp, maxLines = 3, softWrap = true, textAlign = androidx.compose.ui.text.style.TextAlign.Center)
                        Text("Compra ${selected.id.take(8)}", fontSize = 13.sp, textAlign = androidx.compose.ui.text.style.TextAlign.Center)
                        Text("Saldo pendiente: ${money(selected.balanceCents)}", fontSize = 14.sp, color = Blue, fontWeight = FontWeight.Bold, textAlign = androidx.compose.ui.text.style.TextAlign.Center)
                    }
                }
            }
            DropdownMenu(expanded = expanded, onDismissRequest = { expanded = false }) {
                purchases.forEach { purchase ->
                    val supplierName = suppliers.firstOrNull { it.id == purchase.supplierId }?.name ?: "Proveedor no disponible"
                    DropdownMenuItem(
                        text = { Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                            Text(supplierName, fontSize = 14.sp, maxLines = 3, softWrap = true)
                            Text("Compra ${purchase.id.take(8)}", fontSize = 13.sp)
                            Text("Pendiente: ${money(purchase.balanceCents)}", fontSize = 14.sp, color = Blue, fontWeight = FontWeight.Bold)
                        } },
                        onClick = { purchaseId = purchase.id; expanded = false }
                    )
                }
            }
        }
        val availableAccounts = bankAccounts.filter { it.active }
        val selectedAccount = availableAccounts.firstOrNull { it.id == selectedBankAccountId }
        val paymentCurrencyCode = if (paymentMethod == "Transferencia") selectedAccount?.currency ?: BusinessCurrency.code else BusinessCurrency.code
        Field("Importe del pago ($paymentCurrencyCode) *", amount, { amount = it }, KeyboardType.Decimal)
        if (paymentCurrencyCode != BusinessCurrency.code) {
            Field("Tasa aplicada: 1 $paymentCurrencyCode = ? ${BusinessCurrency.code}", exchangeRateText, { exchangeRateText = it }, KeyboardType.Decimal)
            val convertedPreview = runCatching {
                val original = Money.amountFromDecimal(amount, paymentCurrencyCode)
                val rate = ExchangeRate.fromDecimal(
                    paymentCurrencyCode, BusinessCurrency.code, exchangeRateText,
                    LocalDate.now().toString(), "Vista previa del pago al proveedor"
                )
                Money.convert(original, rate)
            }.getOrNull()
            if (convertedPreview != null) {
                Text("Se aplicará a la deuda: ${BusinessCurrency.code} ${Money.amountToDecimal(convertedPreview)}", color = Green, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
            }
        }

        Box {
            OutlinedButton(onClick = { methodExpanded = true }, modifier = Modifier.fillMaxWidth(), shape = RoundedCornerShape(14.dp), colors = ButtonDefaults.outlinedButtonColors(contentColor = Blue)) { Text("Método: $paymentMethod", maxLines = 2, softWrap = true, textAlign = androidx.compose.ui.text.style.TextAlign.Center, overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis) }
            DropdownMenu(expanded = methodExpanded, onDismissRequest = { methodExpanded = false }) {
                listOf("Efectivo", "Transferencia").forEach { method ->
                    DropdownMenuItem(text = { Text(method) }, onClick = { paymentMethod = method; methodExpanded = false })
                }
            }
        }
        if (paymentMethod == "Transferencia") {
            Box {
                OutlinedButton(
                    onClick = { bankAccountExpanded = true },
                    enabled = availableAccounts.isNotEmpty(),
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(14.dp),
                    colors = ButtonDefaults.outlinedButtonColors(contentColor = Blue)
                ) {
                    Text(
                        selectedAccount?.let { "Cuenta bancaria: ${it.bankName} · ${it.accountName} · ${it.currency}" }
                            ?: "Seleccionar cuenta bancaria *",
                        maxLines = 2,
                        softWrap = true,
                        textAlign = androidx.compose.ui.text.style.TextAlign.Center
                    )
                }
                DropdownMenu(expanded = bankAccountExpanded, onDismissRequest = { bankAccountExpanded = false }) {
                    availableAccounts.forEach { account ->
                        DropdownMenuItem(
                            text = { Text("${account.bankName} · ${account.accountName} · ${account.currency}") },
                            onClick = {
                                selectedBankAccountId = account.id
                                bankAccountExpanded = false
                            }
                        )
                    }
                }
            }
            if (availableAccounts.isEmpty()) {
                Text("Registra primero una cuenta bancaria activa en Flujo de efectivo.", color = Gold, fontSize = 12.sp)
            }
        } else {
            selectedBankAccountId = ""
            exchangeRateText = ""
        }
        Field("Nota", note, { note = it })
        if (error != null) Text(error!!, color = Red, fontSize = 13.sp, lineHeight = 18.sp)
        val paymentPreviewValid = runCatching {
            val original = Money.amountFromDecimal(amount, paymentCurrencyCode)
            if (paymentCurrencyCode == BusinessCurrency.code) original
            else Money.convert(
                original,
                ExchangeRate.fromDecimal(
                    paymentCurrencyCode, BusinessCurrency.code, exchangeRateText,
                    LocalDate.now().toString(), "Validación del pago al proveedor"
                )
            )
        }.getOrNull()
        Button(enabled = purchaseId.isNotBlank() && paymentPreviewValid != null && paymentPreviewValid.minorUnits > 0L && !busy && (paymentMethod != "Transferencia" || selectedAccount != null), onClick = {
            busy = true
            error = null
            scope.launch {
                try {
                    val original = Money.amountFromDecimal(amount, paymentCurrencyCode)
                    val rate = if (paymentCurrencyCode == BusinessCurrency.code) null else ExchangeRate.fromDecimal(
                        paymentCurrencyCode, BusinessCurrency.code, exchangeRateText,
                        LocalDate.now().toString(), "Tasa indicada al registrar el pago al proveedor"
                    )
                    val baseAmount = if (rate == null) original else Money.convert(original, rate)
                    save(
                        purchaseId.trim(), baseAmount.minorUnits, note, paymentMethod, operationKey,
                        selectedBankAccountId.takeIf { paymentMethod == "Transferencia" },
                        paymentCurrencyCode, original.minorUnits, rate?.rate?.toPlainString()
                    )
                    purchaseId = ""; amount = ""; note = ""; exchangeRateText = ""; paymentMethod = "Efectivo"; selectedBankAccountId = ""; operationKey = UUID.randomUUID().toString()
                }
                catch (cancelled: kotlinx.coroutines.CancellationException) { throw cancelled }
catch (e: Exception) { error = e.message ?: "No se pudo registrar el pago." }
                finally { busy = false }
            }
        }, modifier = Modifier.fillMaxWidth(), shape = RoundedCornerShape(14.dp), colors = ButtonDefaults.buttonColors(containerColor = Blue)) { Text(if (busy) "Registrando…" else "Registrar pago", fontWeight = FontWeight.Bold) }
    }
}
@Composable
private fun OpeningBalancePaymentEditor(
    title: String,
    dao: GestionProDao,
    customerAccount: Boolean,
    refreshKey: Int,
    save: suspend (String, String, String, String, String, String?) -> Unit
) {
    var accounts by remember(title, refreshKey) { mutableStateOf(emptyList<OpeningBalanceAccountRow>()) }
    var bankAccounts by remember(title, refreshKey) { mutableStateOf(emptyList<BankAccountEntity>()) }
    var selectedBankAccountId by rememberSaveable(title) { mutableStateOf("") }
    var bankAccountExpanded by remember { mutableStateOf(false) }
    var accountId by rememberSaveable(title) { mutableStateOf("") }
    var operationKey by rememberSaveable(title) { mutableStateOf(UUID.randomUUID().toString()) }
    var expanded by remember { mutableStateOf(false) }
    var amount by rememberSaveable(title) { mutableStateOf("") }
    var note by rememberSaveable(title) { mutableStateOf("") }
    var paymentMethod by rememberSaveable(title) { mutableStateOf("Efectivo") }
    var methodExpanded by remember { mutableStateOf(false) }
    var busy by remember { mutableStateOf(false) }
    var loading by remember { mutableStateOf(true) }
    var error by remember { mutableStateOf<String?>(null) }
    val scope = rememberCoroutineScope()

    LaunchedEffect(customerAccount, refreshKey) {
        loading = true
        try {
            val loaded = withContext(Dispatchers.IO) {
                Pair(
                    if (customerAccount) dao.openCustomerOpeningBalances()
                    else dao.openSupplierOpeningBalances(),
                    dao.activeBankAccounts().filter { it.currency == BusinessCurrency.code }
                )
            }
            accounts = loaded.first
            bankAccounts = loaded.second
            if (bankAccounts.none { it.id == selectedBankAccountId && it.currency == BusinessCurrency.code }) selectedBankAccountId = ""
            if (accounts.none { it.id == accountId }) accountId = ""
            error = null
        } catch (cancelled: kotlinx.coroutines.CancellationException) { throw cancelled }
catch (failure: Exception) {
            error = failure.message ?: "No se pudieron cargar los saldos iniciales pendientes."
        } finally {
            loading = false
        }
    }

    val selected = accounts.firstOrNull { it.id == accountId }
    EditorCard(title) {
        Box {
            OutlinedButton(
                onClick = { expanded = true },
                modifier = Modifier.fillMaxWidth(),
                enabled = accounts.isNotEmpty() && !busy,
                shape = RoundedCornerShape(14.dp),
                colors = ButtonDefaults.outlinedButtonColors(contentColor = Blue)
            ) {
                if (selected == null) {
                    Text(if (customerAccount) "Seleccionar cliente con saldo inicial pendiente" else "Seleccionar proveedor con saldo inicial pendiente", fontSize = 14.sp, textAlign = androidx.compose.ui.text.style.TextAlign.Center)
                } else {
                    Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(3.dp)) {
                        Text(selected.name, fontSize = 14.sp, maxLines = 3, softWrap = true, textAlign = androidx.compose.ui.text.style.TextAlign.Center)
                        Text("Deuda inicial: ${money(selected.openingBalanceCents)}", fontSize = 13.sp, textAlign = androidx.compose.ui.text.style.TextAlign.Center)
                        Text("Pendiente: ${money(selected.balanceCents)}", fontSize = 14.sp, color = Blue, fontWeight = FontWeight.Bold, textAlign = androidx.compose.ui.text.style.TextAlign.Center)
                    }
                }
            }
            DropdownMenu(expanded = expanded, onDismissRequest = { expanded = false }) {
                accounts.forEach { account ->
                    DropdownMenuItem(
                        text = { Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
                            Text(account.name, fontSize = 14.sp, maxLines = 3, softWrap = true)
                            Text("Pendiente: ${money(account.balanceCents)}", fontSize = 14.sp, color = Blue, fontWeight = FontWeight.Bold)
                        } },
                        onClick = { accountId = account.id; expanded = false }
                    )
                }
            }
        }
        if (selected != null) {
            Text(
                "Saldo original: ${money(selected.openingBalanceCents)} · Abonado: ${money(selected.paidCents)} · Restante: ${money(selected.balanceCents)}",
                color = Muted,
                fontSize = 13.sp
            )
        }
        Field("Importe del ${if (customerAccount) "abono" else "pago"} (${BusinessCurrency.symbol()}) *", amount, { amount = it }, KeyboardType.Decimal)
        Box {
            OutlinedButton(onClick = { methodExpanded = true }, modifier = Modifier.fillMaxWidth(), shape = RoundedCornerShape(14.dp), colors = ButtonDefaults.outlinedButtonColors(contentColor = Blue)) {
                Text("Método: $paymentMethod", maxLines = 2, softWrap = true, textAlign = androidx.compose.ui.text.style.TextAlign.Center, overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis)
            }
            DropdownMenu(expanded = methodExpanded, onDismissRequest = { methodExpanded = false }) {
                listOf("Efectivo", "Transferencia").forEach { method ->
                    DropdownMenuItem(text = { Text(method) }, onClick = { paymentMethod = method; methodExpanded = false })
                }
            }
        }
        if (paymentMethod == "Transferencia") {
            val selectedBank = bankAccounts.firstOrNull { it.id == selectedBankAccountId }
            Box {
                OutlinedButton(onClick = { bankAccountExpanded = true }, enabled = bankAccounts.isNotEmpty(),
                    modifier = Modifier.fillMaxWidth(), shape = RoundedCornerShape(14.dp),
                    colors = ButtonDefaults.outlinedButtonColors(contentColor = Blue)) {
                    Text(selectedBank?.let { "Cuenta bancaria: ${it.bankName} · ${it.accountName} · ${it.currency}" }
                        ?: "Seleccionar cuenta bancaria *", maxLines = 2, softWrap = true,
                        textAlign = androidx.compose.ui.text.style.TextAlign.Center)
                }
                DropdownMenu(expanded = bankAccountExpanded, onDismissRequest = { bankAccountExpanded = false }) {
                    bankAccounts.forEach { bank ->
                        DropdownMenuItem(text = { Text("${bank.bankName} · ${bank.accountName} · ${bank.currency}") },
                            onClick = { selectedBankAccountId = bank.id; bankAccountExpanded = false })
                    }
                }
            }
            if (bankAccounts.isEmpty()) Text("Registra primero una cuenta bancaria activa.", color = Gold, fontSize = 12.sp)
        } else selectedBankAccountId = ""
        Field("Nota", note, { note = it })
        if (error != null) Text(error!!, color = Red, fontSize = 13.sp, lineHeight = 18.sp)
        if (loading) {
            Text("Consultando saldos iniciales pendientes…", color = Muted, fontSize = 12.sp)
        } else if (accounts.isEmpty() && error == null) {
            Text("No hay saldos iniciales pendientes en esta cuenta.", color = Muted, fontSize = 12.sp)
        }
        Button(
            enabled = selected != null && amount.isNotBlank() && !busy &&
                (paymentMethod != "Transferencia" || bankAccounts.any { it.id == selectedBankAccountId }),
            onClick = {
                busy = true
                error = null
                scope.launch {
                    try {
                        save(accountId, amount, note, paymentMethod, operationKey,
                            selectedBankAccountId.takeIf { paymentMethod == "Transferencia" })
                        accountId = ""
                        amount = ""
                        note = ""
                        paymentMethod = "Efectivo"
                        selectedBankAccountId = ""
                        operationKey = UUID.randomUUID().toString()
                    } catch (cancelled: kotlinx.coroutines.CancellationException) { throw cancelled }
catch (failure: Exception) {
                        error = failure.message ?: "No se pudo registrar el movimiento."
                    } finally {
                        busy = false
                    }
                }
            },
            modifier = Modifier.fillMaxWidth()
        ) { Text(if (busy) "Registrando…" else if (customerAccount) "Registrar abono a deuda inicial" else "Registrar pago de deuda inicial") }
    }
}

@Composable
private fun OpeningBalancePaymentEditor(
    title: String,
    dao: GestionProDao,
    customerAccount: Boolean,
    refreshKey: Int,
    save: suspend (String, String, String, String, String) -> Unit
) {
    var accounts by remember(title, refreshKey) { mutableStateOf(emptyList<OpeningBalanceAccountRow>()) }
    var accountId by rememberSaveable(title) { mutableStateOf("") }
    var operationKey by rememberSaveable(title) { mutableStateOf(UUID.randomUUID().toString()) }
    var expanded by remember { mutableStateOf(false) }
    var amount by rememberSaveable(title) { mutableStateOf("") }
    var note by rememberSaveable(title) { mutableStateOf("") }
    var paymentMethod by rememberSaveable(title) { mutableStateOf("Efectivo") }
    var methodExpanded by remember { mutableStateOf(false) }
    var busy by remember { mutableStateOf(false) }
    var loading by remember { mutableStateOf(true) }
    var error by remember { mutableStateOf<String?>(null) }
    val scope = rememberCoroutineScope()

    LaunchedEffect(customerAccount, refreshKey) {
        loading = true
        try {
            accounts = withContext(Dispatchers.IO) {
                if (customerAccount) dao.openCustomerOpeningBalances()
                else dao.openSupplierOpeningBalances()
            }
            if (accounts.none { it.id == accountId }) accountId = ""
            error = null
        } catch (cancelled: kotlinx.coroutines.CancellationException) { throw cancelled }
catch (failure: Exception) {
            error = failure.message ?: "No se pudieron cargar los saldos iniciales pendientes."
        } finally {
            loading = false
        }
    }

    val selected = accounts.firstOrNull { it.id == accountId }
    EditorCard(title) {
        Box {
            OutlinedButton(
                onClick = { expanded = true },
                modifier = Modifier.fillMaxWidth(),
                enabled = accounts.isNotEmpty() && !busy,
                shape = RoundedCornerShape(14.dp),
                colors = ButtonDefaults.outlinedButtonColors(contentColor = Blue)
            ) {
                if (selected == null) {
                    Text(if (customerAccount) "Seleccionar cliente con saldo inicial pendiente" else "Seleccionar proveedor con saldo inicial pendiente", fontSize = 14.sp, textAlign = androidx.compose.ui.text.style.TextAlign.Center)
                } else {
                    Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(3.dp)) {
                        Text(selected.name, fontSize = 14.sp, maxLines = 3, softWrap = true, textAlign = androidx.compose.ui.text.style.TextAlign.Center)
                        Text("Deuda inicial: ${money(selected.openingBalanceCents)}", fontSize = 13.sp, textAlign = androidx.compose.ui.text.style.TextAlign.Center)
                        Text("Pendiente: ${money(selected.balanceCents)}", fontSize = 14.sp, color = Blue, fontWeight = FontWeight.Bold, textAlign = androidx.compose.ui.text.style.TextAlign.Center)
                    }
                }
            }
            DropdownMenu(expanded = expanded, onDismissRequest = { expanded = false }) {
                accounts.forEach { account ->
                    DropdownMenuItem(
                        text = { Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
                            Text(account.name, fontSize = 14.sp, maxLines = 3, softWrap = true)
                            Text("Pendiente: ${money(account.balanceCents)}", fontSize = 14.sp, color = Blue, fontWeight = FontWeight.Bold)
                        } },
                        onClick = { accountId = account.id; expanded = false }
                    )
                }
            }
        }
        if (selected != null) {
            Text(
                "Saldo original: ${money(selected.openingBalanceCents)} · Abonado: ${money(selected.paidCents)} · Restante: ${money(selected.balanceCents)}",
                color = Muted,
                fontSize = 13.sp
            )
        }
        Field("Importe del ${if (customerAccount) "abono" else "pago"} (${BusinessCurrency.symbol()}) *", amount, { amount = it }, KeyboardType.Decimal)
        Box {
            OutlinedButton(onClick = { methodExpanded = true }, modifier = Modifier.fillMaxWidth(), shape = RoundedCornerShape(14.dp), colors = ButtonDefaults.outlinedButtonColors(contentColor = Blue)) {
                Text("Método: $paymentMethod", maxLines = 2, softWrap = true, textAlign = androidx.compose.ui.text.style.TextAlign.Center, overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis)
            }
            DropdownMenu(expanded = methodExpanded, onDismissRequest = { methodExpanded = false }) {
                listOf("Efectivo", "Transferencia").forEach { method ->
                    DropdownMenuItem(text = { Text(method) }, onClick = { paymentMethod = method; methodExpanded = false })
                }
            }
        }
        Field("Nota", note, { note = it })
        if (error != null) Text(error!!, color = Red, fontSize = 13.sp, lineHeight = 18.sp)
        if (loading) {
            Text("Consultando saldos iniciales pendientes…", color = Muted, fontSize = 12.sp)
        } else if (accounts.isEmpty() && error == null) {
            Text("No hay saldos iniciales pendientes en esta cuenta.", color = Muted, fontSize = 12.sp)
        }
        Button(
            enabled = selected != null && amount.isNotBlank() && !busy,
            onClick = {
                busy = true
                error = null
                scope.launch {
                    try {
                        save(accountId, amount, note, paymentMethod, operationKey)
                        accountId = ""
                        amount = ""
                        note = ""
                        paymentMethod = "Efectivo"
                        operationKey = UUID.randomUUID().toString()
                    } catch (cancelled: kotlinx.coroutines.CancellationException) { throw cancelled }
catch (failure: Exception) {
                        error = failure.message ?: "No se pudo registrar el movimiento."
                    } finally {
                        busy = false
                    }
                }
            },
            modifier = Modifier.fillMaxWidth()
        ) { Text(if (busy) "Registrando…" else if (customerAccount) "Registrar abono a deuda inicial" else "Registrar pago de deuda inicial") }
    }
}

@Composable
private fun PaymentEditor(sales: List<SaleEntity>, customers: List<CustomerEntity>, bankAccounts: List<BankAccountEntity>, save: suspend (String, String, String, String, String, String?) -> Unit) {
    var saleId by rememberSaveable { mutableStateOf("") }
    var operationKey by rememberSaveable { mutableStateOf(UUID.randomUUID().toString()) }
    var expanded by remember { mutableStateOf(false) }
    var amount by rememberSaveable { mutableStateOf("") }
    var note by rememberSaveable { mutableStateOf("") }
    var paymentMethod by rememberSaveable { mutableStateOf("Efectivo") }
    var methodExpanded by remember { mutableStateOf(false) }
    var selectedBankAccountId by rememberSaveable { mutableStateOf("") }
    var bankAccountExpanded by remember { mutableStateOf(false) }
    var busy by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    val scope = rememberCoroutineScope()
    EditorCard("Registrar abono a una venta") {
        Box {
            OutlinedButton(onClick = { expanded = true }, modifier = Modifier.fillMaxWidth(), enabled = sales.isNotEmpty(), shape = RoundedCornerShape(14.dp), colors = ButtonDefaults.outlinedButtonColors(contentColor = Blue)) {
                val selected = sales.firstOrNull { it.id == saleId }
                Column(verticalArrangement = Arrangement.spacedBy(2.dp), modifier = Modifier.fillMaxWidth()) {
                    val sale = selected
                    if (sale == null) Text("Seleccionar venta pendiente", textAlign = androidx.compose.ui.text.style.TextAlign.Center)
                    else {
                        val customerName = customers.firstOrNull { it.id == sale.customerId }?.name ?: "Venta directa"
                        Text(customerName, fontSize = 14.sp, maxLines = 3, softWrap = true, textAlign = androidx.compose.ui.text.style.TextAlign.Center)
                        Text("Venta ${sale.id.take(8)}", fontSize = 13.sp, textAlign = androidx.compose.ui.text.style.TextAlign.Center)
                        Text("Saldo pendiente: ${money(sale.balanceCents)}", fontSize = 14.sp, color = Blue, fontWeight = FontWeight.Bold, textAlign = androidx.compose.ui.text.style.TextAlign.Center)
                    }
                }
            }
            DropdownMenu(expanded = expanded, onDismissRequest = { expanded = false }) {
                sales.forEach { s ->
                    val customerName = customers.firstOrNull { it.id == s.customerId }?.name ?: "Venta directa"
                    DropdownMenuItem(
                        text = { Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                            Text(customerName, fontSize = 14.sp, maxLines = 3, softWrap = true)
                            Text("Venta ${s.id.take(8)}", fontSize = 13.sp)
                            Text("Pendiente: ${money(s.balanceCents)}", fontSize = 14.sp, color = Blue, fontWeight = FontWeight.Bold)
                        } },
                        onClick = { saleId = s.id; expanded = false }
                    )
                }
            }
        }
        Field("Importe del abono (${BusinessCurrency.symbol()}) *", amount, { amount = it }, KeyboardType.Decimal)

        Box {
            OutlinedButton(onClick = { methodExpanded = true }, modifier = Modifier.fillMaxWidth(), shape = RoundedCornerShape(14.dp), colors = ButtonDefaults.outlinedButtonColors(contentColor = Blue)) { Text("Método: $paymentMethod", maxLines = 2, softWrap = true, textAlign = androidx.compose.ui.text.style.TextAlign.Center, overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis) }
            DropdownMenu(expanded = methodExpanded, onDismissRequest = { methodExpanded = false }) {
                listOf("Efectivo", "Transferencia").forEach { method ->
                    DropdownMenuItem(text = { Text(method) }, onClick = { paymentMethod = method; methodExpanded = false })
                }
            }
        }
        if (paymentMethod == "Transferencia") {
            val availableAccounts = bankAccounts.filter { it.active && it.currency == BusinessCurrency.code }
            val selectedAccount = availableAccounts.firstOrNull { it.id == selectedBankAccountId }
            Box {
                OutlinedButton(
                    onClick = { bankAccountExpanded = true },
                    enabled = availableAccounts.isNotEmpty(),
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(14.dp),
                    colors = ButtonDefaults.outlinedButtonColors(contentColor = Blue)
                ) {
                    Text(
                        selectedAccount?.let { "Cuenta bancaria: ${it.bankName} · ${it.accountName} · ${it.currency}" }
                            ?: "Seleccionar cuenta bancaria *",
                        maxLines = 2,
                        softWrap = true,
                        textAlign = androidx.compose.ui.text.style.TextAlign.Center
                    )
                }
                DropdownMenu(expanded = bankAccountExpanded, onDismissRequest = { bankAccountExpanded = false }) {
                    availableAccounts.forEach { account ->
                        DropdownMenuItem(
                            text = { Text("${account.bankName} · ${account.accountName} · ${account.currency}") },
                            onClick = {
                                selectedBankAccountId = account.id
                                bankAccountExpanded = false
                            }
                        )
                    }
                }
            }
            if (availableAccounts.isEmpty()) {
                Text("Registra primero una cuenta bancaria activa en Flujo de efectivo.", color = Gold, fontSize = 12.sp)
            }
        } else {
            selectedBankAccountId = ""
        }
        Field("Nota", note, { note = it })
        if (error != null) Text(error!!, color = Red, fontSize = 13.sp, lineHeight = 18.sp)
        Button(enabled = saleId.isNotBlank() && amount.isNotBlank() && !busy && (paymentMethod != "Transferencia" || bankAccounts.any { it.active && it.currency == BusinessCurrency.code && it.id == selectedBankAccountId }), onClick = {
            busy = true
            error = null
            scope.launch {
                try { save(saleId.trim(), amount, note, paymentMethod, operationKey, selectedBankAccountId.takeIf { paymentMethod == "Transferencia" }); saleId = ""; amount = ""; note = ""; paymentMethod = "Efectivo"; selectedBankAccountId = ""; operationKey = UUID.randomUUID().toString() }
                catch (cancelled: kotlinx.coroutines.CancellationException) { throw cancelled }
catch (e: Exception) { error = e.message ?: "No se pudo registrar el abono." }
                finally { busy = false }
            }
        }, modifier = Modifier.fillMaxWidth(), shape = RoundedCornerShape(14.dp), colors = ButtonDefaults.buttonColors(containerColor = Blue)) { Text(if (busy) "Registrando…" else "Registrar abono", fontWeight = FontWeight.Bold) }
    }
}
@Composable
private fun BankAccountsLedgerSettings(
    accounts: List<BankAccountEntity>,
    balances: List<BankAccountBalanceRow>,
    create: suspend (BankAccountEntity) -> Unit,
    deactivate: suspend (String) -> Unit,
    recordOpeningBalance: suspend (BankAccountOpeningBalanceEntity) -> Unit
) {
    var bankName by rememberSaveable { mutableStateOf("") }
    var accountName by rememberSaveable { mutableStateOf("") }
    var openingAccountId by rememberSaveable { mutableStateOf<String?>(null) }
    var openingDate by rememberSaveable { mutableStateOf(LocalDate.now().toString()) }
    var openingAmount by rememberSaveable { mutableStateOf("") }
    var openingNote by rememberSaveable { mutableStateOf("") }
    var currency by rememberSaveable { mutableStateOf(BusinessCurrency.code) }
    var currencyMenu by remember { mutableStateOf(false) }
    var expanded by rememberSaveable { mutableStateOf(false) }
    var busy by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    val scope = rememberCoroutineScope()
    val openingAccountCurrency = accounts.firstOrNull { it.id == openingAccountId }?.currency ?: BusinessCurrency.code
    LaunchedEffect(accounts) {
        if (accounts.none { it.id == openingAccountId }) {
            openingAccountId = accounts.firstOrNull()?.id
        }
    }

    CollapsibleEditorCard(
        "Cuentas bancarias",
        "Registra todas tus cuentas. Cada una conserva su moneda y sus movimientos; las cuentas antiguas no se asignan automáticamente.",
        expanded,
        { expanded = it }
    ) {
        Field("Banco *", bankName, { bankName = it; error = null })
        Field("Nombre o referencia de la cuenta *", accountName, { accountName = it; error = null })
        Box {
            OutlinedButton(onClick = { currencyMenu = true }, modifier = Modifier.fillMaxWidth()) {
                Text("Moneda de la cuenta: $currency")
            }
            DropdownMenu(expanded = currencyMenu, onDismissRequest = { currencyMenu = false }) {
                DropdownMenuItem(text = { Text("DOP · Peso dominicano") }, onClick = { currency = "DOP"; currencyMenu = false })
                DropdownMenuItem(text = { Text("USD · Dólar estadounidense") }, onClick = { currency = "USD"; currencyMenu = false })
            }
        }
        if (error != null) Text(error.orEmpty(), color = Red, fontSize = 13.sp)
        Button(
            enabled = !busy && bankName.isNotBlank() && accountName.isNotBlank(),
            onClick = {
                busy = true
                error = null
                val now = LocalDateTime.now().toString()
                val account = BankAccountEntity(
                    id = UUID.randomUUID().toString(),
                    bankName = bankName.trim(),
                    accountName = accountName.trim(),
                    currency = currency,
                    active = true,
                    createdAt = now,
                    updatedAt = now
                )
                scope.launch {
                    try {
                        create(account)
                        bankName = ""
                        accountName = ""
                    } catch (cancelled: kotlinx.coroutines.CancellationException) { throw cancelled }
                    catch (failure: Exception) {
                        error = failure.message ?: "No se pudo registrar la cuenta bancaria."
                    } finally {
                        busy = false
                    }
                }
            },
            modifier = Modifier.fillMaxWidth(),
            colors = ButtonDefaults.buttonColors(containerColor = Blue, contentColor = Navy)
        ) { Text(if (busy) "Guardando…" else "Agregar cuenta bancaria", fontWeight = FontWeight.Bold) }

        if (accounts.isEmpty()) {
            Text("Todavía no hay cuentas bancarias activas.", color = Muted, fontSize = 12.sp)
        } else {
            Text("CUENTAS ACTIVAS · ${accounts.size}", color = Blue, fontWeight = FontWeight.Bold)
            accounts.forEach { account ->
                Row(
                    Modifier.fillMaxWidth().background(Panel, RoundedCornerShape(12.dp)).padding(12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                        Text(account.bankName, color = Color.White, fontWeight = FontWeight.Bold)
                        Text("${account.accountName} · ${account.currency}", color = Muted, fontSize = 12.sp)
                    }
                    TextButton(
                        enabled = !busy,
                        onClick = {
                            busy = true
                            scope.launch {
                                try {
                                    deactivate(account.id)
                                } catch (cancelled: kotlinx.coroutines.CancellationException) { throw cancelled }
                                catch (failure: Exception) {
                                    error = failure.message ?: "No se pudo desactivar la cuenta."
                                } finally {
                                    busy = false
                                }
                            }
                        }
                    ) { Text("Desactivar", color = Gold) }
                }
            }
            Text("SALDOS POR CUENTA", color = Blue, fontWeight = FontWeight.Bold)
            balances.forEach { balance ->
                val formatted = BigDecimal.valueOf(balance.availableCents, 2).toPlainString()
                PanelCard(
                    "${balance.bankName} · ${balance.accountName}" + if (balance.active) "" else " · Inactiva",
                    "Saldo vinculado: ${balance.currency} $formatted" +
                        (balance.openingBusinessDate?.let { "\nApertura: $it" } ?: "\nSin saldo inicial propio")
                )
            }
            Text(
                "Este saldo incluye aperturas, depósitos, retiros, transferencias internas y movimientos vinculados de cobros, pagos, gastos y reembolsos. Los movimientos históricos que no tenían una cuenta identificada permanecen sin asignar.",
                color = Muted,
                fontSize = 11.sp,
                lineHeight = 16.sp
            )
            Text("REGISTRAR SALDO INICIAL DE UNA CUENTA", color = Blue, fontWeight = FontWeight.Bold)
            BankAccountPicker("Cuenta", accounts, openingAccountId, { openingAccountId = it })
            Field("Fecha de apertura (AAAA-MM-DD)", openingDate, { openingDate = it.take(10) })
            Field("Saldo inicial ($openingAccountCurrency)", openingAmount, { openingAmount = it.filter { ch -> ch.isDigit() || ch == '.' || ch == ',' } }, KeyboardType.Decimal)
            Field("Nota (opcional)", openingNote, { openingNote = it })
            Button(
                enabled = !busy && openingAccountId != null && openingDate.isNotBlank() && openingAmount.isNotBlank() &&
                    runCatching { cents(openingAmount) >= 0L }.getOrDefault(false),
                onClick = {
                    val now = LocalDateTime.now().toString()
                    val entry = BankAccountOpeningBalanceEntity(
                        id = UUID.randomUUID().toString(),
                        bankAccountId = openingAccountId!!,
                        businessDate = openingDate,
                        amountCents = cents(openingAmount),
                        note = openingNote,
                        createdAt = now
                    )
                    busy = true
                    scope.launch {
                        try {
                            recordOpeningBalance(entry)
                            openingAmount = ""
                            openingNote = ""
                        } catch (cancelled: kotlinx.coroutines.CancellationException) { throw cancelled }
                        catch (failure: Exception) {
                            error = failure.message ?: "No se pudo registrar el saldo inicial."
                        } finally {
                            busy = false
                        }
                    }
                },
                modifier = Modifier.fillMaxWidth(),
                colors = ButtonDefaults.buttonColors(containerColor = Blue, contentColor = Navy)
            ) { Text("Guardar saldo inicial", fontWeight = FontWeight.Bold) }
        }
        if (accounts.isEmpty() && balances.isNotEmpty()) {
            Text("HISTORIAL DE CUENTAS INACTIVAS", color = Blue, fontWeight = FontWeight.Bold)
            balances.forEach { balance ->
                val formatted = BigDecimal.valueOf(balance.availableCents, 2).toPlainString()
                PanelCard(
                    "${balance.bankName} · ${balance.accountName} · Inactiva",
                    "Saldo vinculado: ${balance.currency} $formatted"
                )
            }
            Text(
                "Las cuentas inactivas conservan sus movimientos y saldos históricos, pero no se pueden seleccionar en operaciones nuevas.",
                color = Muted,
                fontSize = 11.sp
            )
        }
    }
}

@Composable
private fun BankAccountPicker(
    label: String,
    accounts: List<BankAccountEntity>,
    selectedId: String?,
    onSelected: (String) -> Unit,
    enabled: Boolean = true
) {
    var menuExpanded by remember { mutableStateOf(false) }
    val selected = accounts.firstOrNull { it.id == selectedId }
    Box {
        OutlinedButton(
            onClick = { menuExpanded = true },
            enabled = enabled && accounts.isNotEmpty(),
            modifier = Modifier.fillMaxWidth()
        ) {
            Text(
                selected?.let { "$label: ${it.bankName} · ${it.accountName} (${it.currency})" }
                    ?: if (accounts.isEmpty()) "No hay cuentas disponibles" else "Seleccionar $label",
                maxLines = 2,
                softWrap = true
            )
        }
        DropdownMenu(expanded = menuExpanded, onDismissRequest = { menuExpanded = false }) {
            accounts.forEach { account ->
                DropdownMenuItem(
                    text = { Text("${account.bankName} · ${account.accountName} (${account.currency})") },
                    onClick = { onSelected(account.id); menuExpanded = false }
                )
            }
        }
    }
}

@Composable
private fun CashBankTransferEditor(
    accounts: List<BankAccountEntity>,
    save: suspend (String, String, String, String, String?, String?) -> Unit
) {
    var operationId by rememberSaveable { mutableStateOf(UUID.randomUUID().toString()) }
    var direction by rememberSaveable { mutableStateOf("CASH_TO_BANK") }
    var sourceAccountId by rememberSaveable { mutableStateOf<String?>(null) }
    var destinationAccountId by rememberSaveable { mutableStateOf<String?>(null) }
    var amount by rememberSaveable { mutableStateOf("") }
    var note by rememberSaveable { mutableStateOf("") }
    var expanded by rememberSaveable { mutableStateOf(false) }
    var busy by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    val scope = rememberCoroutineScope()
    val needsSource = direction == "BANK_TO_CASH" || direction == "BANK_TO_BANK"
    val needsDestination = direction == "CASH_TO_BANK" || direction == "BANK_TO_BANK"
    val sourceAccount = accounts.firstOrNull { it.id == sourceAccountId }
    val cashCurrencyAccounts = accounts.filter { it.currency == BusinessCurrency.code }
    val sourceOptions = if (direction == "BANK_TO_BANK") accounts else cashCurrencyAccounts
    val destinationOptions = if (direction == "BANK_TO_BANK" && sourceAccount != null) {
        accounts.filter { it.currency == sourceAccount.currency && it.id != sourceAccount.id }
    } else if (direction == "CASH_TO_BANK") cashCurrencyAccounts else emptyList()
    val accountSelectionValid =
        (!needsSource || sourceOptions.any { it.id == sourceAccountId }) &&
        (!needsDestination || destinationOptions.any { it.id == destinationAccountId }) &&
        (direction != "BANK_TO_BANK" || sourceAccountId != destinationAccountId)
    val transferCurrency = if (direction == "BANK_TO_BANK") sourceAccount?.currency ?: BusinessCurrency.code else BusinessCurrency.code

    CollapsibleEditorCard(
        "Depósitos y transferencias entre cuentas",
        "Selecciona las cuentas implicadas. Los movimientos internos no se contabilizan como ventas, ingresos, gastos ni utilidad.",
        expanded,
        { expanded = it }
    ) {
        Text("Tipo de movimiento", color = Muted, fontSize = 12.sp)
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            OutlinedButton(
                onClick = { direction = "CASH_TO_BANK"; sourceAccountId = null; destinationAccountId = null; error = null },
                modifier = Modifier.weight(1f),
                shape = RoundedCornerShape(12.dp),
                colors = ButtonDefaults.outlinedButtonColors(contentColor = if (direction == "CASH_TO_BANK") Green else Muted)
            ) { Text("Caja → banco", maxLines = 2, textAlign = androidx.compose.ui.text.style.TextAlign.Center) }
            OutlinedButton(
                onClick = { direction = "BANK_TO_CASH"; sourceAccountId = null; destinationAccountId = null; error = null },
                modifier = Modifier.weight(1f),
                shape = RoundedCornerShape(12.dp),
                colors = ButtonDefaults.outlinedButtonColors(contentColor = if (direction == "BANK_TO_CASH") Gold else Muted)
            ) { Text("Banco → caja", maxLines = 2, textAlign = androidx.compose.ui.text.style.TextAlign.Center) }
        }
        OutlinedButton(
            onClick = { direction = "BANK_TO_BANK"; sourceAccountId = null; destinationAccountId = null; error = null },
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(12.dp),
            colors = ButtonDefaults.outlinedButtonColors(contentColor = if (direction == "BANK_TO_BANK") Blue else Muted)
        ) { Text("Transferencia entre bancos", maxLines = 1) }

        if (needsSource) {
            Text("Cuenta de origen", color = Muted, fontSize = 12.sp)
            BankAccountPicker(
                "Origen",
                sourceOptions,
                sourceAccountId,
                { sourceAccountId = it; destinationAccountId = null; error = null }
            )
        }
        if (needsDestination) {
            Text("Cuenta de destino", color = Muted, fontSize = 12.sp)
            BankAccountPicker(
                "Destino",
                destinationOptions,
                destinationAccountId,
                { destinationAccountId = it; error = null },
                enabled = direction != "BANK_TO_BANK" || sourceAccount != null
            )
        }
        if (direction == "BANK_TO_BANK" && sourceAccount != null && destinationOptions.isEmpty()) {
            Text("No hay otra cuenta activa en ${sourceAccount.currency} para recibir esta transferencia.", color = Gold, fontSize = 12.sp)
        }
        if (direction != "BANK_TO_BANK" && cashCurrencyAccounts.isEmpty()) {
            Text("Registra una cuenta bancaria en ${BusinessCurrency.code} para continuar.", color = Gold, fontSize = 12.sp)
        }
        Field("Importe ($transferCurrency) *", amount, { amount = it.filter { ch -> ch.isDigit() || ch == '.' || ch == ',' } }, KeyboardType.Decimal)
        Field("Nota o referencia (opcional)", note, { note = it })
        if (error != null) Text(error!!, color = Red, fontSize = 13.sp, lineHeight = 18.sp)
        Button(
            enabled = !busy && accountSelectionValid && amount.isNotBlank() && runCatching { cents(amount) > 0L }.getOrDefault(false),
            onClick = {
                busy = true
                error = null
                scope.launch {
                    try {
                        save(operationId, direction, amount, note, sourceAccountId, destinationAccountId)
                        operationId = UUID.randomUUID().toString()
                        sourceAccountId = null
                        destinationAccountId = null
                        amount = ""
                        note = ""
                        expanded = false
                    } catch (cancelled: kotlinx.coroutines.CancellationException) { throw cancelled }
                    catch (failure: Exception) {
                        error = failure.message ?: "No se pudo registrar el movimiento interno."
                    } finally {
                        busy = false
                    }
                }
            },
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(14.dp),
            colors = ButtonDefaults.buttonColors(containerColor = Blue, contentColor = Navy)
        ) {
            Text(
                if (busy) "Registrando…" else when (direction) {
                    "CASH_TO_BANK" -> "Registrar depósito"
                    "BANK_TO_CASH" -> "Registrar retiro"
                    else -> "Registrar transferencia entre bancos"
                },
                fontWeight = FontWeight.Bold
            )
        }
    }
}

@Composable
private fun CashOpeningBalanceEditor(
    history: List<CashOpeningBalanceEntity>,
    save: suspend (String, String, String, String) -> Unit
) {
    val scope = rememberCoroutineScope()
    var operationId by rememberSaveable { mutableStateOf(UUID.randomUUID().toString()) }
    var businessDate by rememberSaveable { mutableStateOf(LocalDate.now().toString()) }
    var amount by rememberSaveable { mutableStateOf("") }
    var note by rememberSaveable { mutableStateOf("") }
    var busy by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    var formExpanded by rememberSaveable { mutableStateOf(false) }
    var historyExpanded by rememberSaveable { mutableStateOf(false) }
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        CollapsibleEditorCard("Saldo inicial de caja", "Registra este dato una sola vez cuando comiences a controlar el efectivo. Las ventas y cobros seguirán actualizando el saldo automáticamente.", formExpanded, { formExpanded = it }) {
            Field("Fecha de apertura (AAAA-MM-DD)", businessDate, { businessDate = it.take(10) })
            Field(
                "Efectivo al abrir (${BusinessCurrency.symbol()})",
                amount,
                { amount = it.filter { ch -> ch.isDigit() || ch == '.' || ch == ',' } },
                KeyboardType.Decimal
            )
            Field("Nota (opcional)", note, { note = it })
            if (error != null) Text(error!!, color = Red, fontSize = 13.sp, lineHeight = 18.sp)
            Button(
                enabled = !busy && businessDate.isNotBlank() && amount.isNotBlank(),
                onClick = {
                    busy = true
                    error = null
                    scope.launch {
                        try {
                            save(operationId, businessDate, amount, note)
                            operationId = UUID.randomUUID().toString()
                            amount = ""
                            note = ""
                            formExpanded = false
                        } catch (cancelled: kotlinx.coroutines.CancellationException) { throw cancelled }
                        catch (failure: Exception) {
                            error = failure.message ?: "No se pudo registrar el saldo inicial."
                        } finally {
                            busy = false
                        }
                    }
                },
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(14.dp),
                colors = ButtonDefaults.buttonColors(containerColor = Blue, contentColor = Navy)
            ) { Text(if (busy) "Guardando…" else "Registrar apertura de caja", fontWeight = FontWeight.Bold) }
        }
        if (history.isNotEmpty()) {
            Row(
                Modifier.fillMaxWidth().clickable { historyExpanded = !historyExpanded },
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text("Historial de aperturas (${history.size})", color = Color.White, fontWeight = FontWeight.Bold)
                Text(if (historyExpanded) "Ocultar" else "Ver historial", color = Blue, fontSize = 12.sp, fontWeight = FontWeight.Bold)
            }
            if (historyExpanded) history.forEach { entry ->
                PanelCard(
                    "${entry.businessDate} · ${money(entry.amountCents)}",
                    (entry.note.ifBlank { "Saldo inicial registrado" }) + " · " + entry.createdAt.take(16)
                )
            }
        }
    }
}

@Composable
private fun BankOpeningBalanceEditor(
    history: List<BankOpeningBalanceEntity>,
    save: suspend (String, String, String, String) -> Unit
) {
    val scope = rememberCoroutineScope()
    var operationId by rememberSaveable { mutableStateOf(UUID.randomUUID().toString()) }
    var businessDate by rememberSaveable { mutableStateOf(LocalDate.now().toString()) }
    var amount by rememberSaveable { mutableStateOf("") }
    var note by rememberSaveable { mutableStateOf("") }
    var busy by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    var formExpanded by rememberSaveable { mutableStateOf(false) }
    var historyExpanded by rememberSaveable { mutableStateOf(false) }
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        CollapsibleEditorCard("Saldo global de banco sin asignar", "Conserva el saldo bancario histórico que todavía no pertenece a una cuenta concreta. Para aperturas individuales, registra el saldo dentro de cada cuenta bancaria.", formExpanded, { formExpanded = it }) {
            Field("Fecha de apertura (AAAA-MM-DD)", businessDate, { businessDate = it.take(10) })
            Field(
                "Saldo global sin asignar (${BusinessCurrency.symbol()})",
                amount,
                { amount = it.filter { ch -> ch.isDigit() || ch == '.' || ch == ',' } },
                KeyboardType.Decimal
            )
            Field("Nota (opcional)", note, { note = it })
            if (error != null) Text(error!!, color = Red, fontSize = 13.sp, lineHeight = 18.sp)
            Button(
                enabled = !busy && businessDate.isNotBlank() && amount.isNotBlank(),
                onClick = {
                    busy = true
                    error = null
                    scope.launch {
                        try {
                            save(operationId, businessDate, amount, note)
                            operationId = UUID.randomUUID().toString()
                            amount = ""
                            note = ""
                            formExpanded = false
                        } catch (cancelled: kotlinx.coroutines.CancellationException) { throw cancelled }
                        catch (failure: Exception) {
                            error = failure.message ?: "No se pudo registrar el saldo inicial."
                        } finally {
                            busy = false
                        }
                    }
                },
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(14.dp),
                colors = ButtonDefaults.buttonColors(containerColor = Blue, contentColor = Navy)
            ) { Text(if (busy) "Guardando…" else "Registrar saldo global sin asignar", fontWeight = FontWeight.Bold) }
        }
        if (history.isNotEmpty()) {
            Row(
                Modifier.fillMaxWidth().clickable { historyExpanded = !historyExpanded },
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text("Historial de aperturas (${history.size})", color = Color.White, fontWeight = FontWeight.Bold)
                Text(if (historyExpanded) "Ocultar" else "Ver historial", color = Blue, fontSize = 12.sp, fontWeight = FontWeight.Bold)
            }
            if (historyExpanded) history.forEach { entry ->
                PanelCard(
                    "${entry.businessDate} · ${money(entry.amountCents)}",
                    (entry.note.ifBlank { "Saldo inicial registrado" }) + " · " + entry.createdAt.take(16)
                )
            }
        }
    }
}

private val DEFAULT_EXPENSE_CATEGORIES = listOf(
    "Supermercado",
    "Transporte",
    "Combustible",
    "Pasajes",
    "Taxi y aplicaciones de transporte",
    "Peluquería y barbería",
    "Entretenimiento",
    "Suscripciones",
    "Viajes y vacaciones",
    "Compras personales",
    "Otros gastos personales",
    "Alquiler",
    "Hipoteca",
    "Electricidad",
    "Agua",
    "Internet",
    "Teléfono",
    "Gas",
    "Pago de préstamos",
    "Pago de tarjetas de crédito"
)

private const val EXPENSE_CUSTOM_CATEGORIES_PREFS = "primordiasyn_expense_categories"
private const val EXPENSE_CUSTOM_CATEGORIES_KEY = "custom_categories"

@Composable
private fun ExpenseEditor(
    bankAccounts: List<BankAccountEntity>,
    save: suspend (String, String, String, String, String, String, String, String, String?) -> Unit
) {
    val context = LocalContext.current
    val preferences = remember(context) {
        context.getSharedPreferences(EXPENSE_CUSTOM_CATEGORIES_PREFS, android.content.Context.MODE_PRIVATE)
    }
    var customCategories by remember {
        mutableStateOf(preferences.getStringSet(EXPENSE_CUSTOM_CATEGORIES_KEY, emptySet()).orEmpty().toList().sorted())
    }
    val categories = remember(customCategories) {
        (DEFAULT_EXPENSE_CATEGORIES + customCategories)
            .distinctBy { it.trim().lowercase(Locale.ROOT) }
            .sortedBy { it.lowercase(Locale.ROOT) }
    }
    var operationId by rememberSaveable { mutableStateOf(UUID.randomUUID().toString()) }
    var category by rememberSaveable { mutableStateOf(DEFAULT_EXPENSE_CATEGORIES.first()) }
    var categoryExpanded by remember { mutableStateOf(false) }
    var showCreateCategory by remember { mutableStateOf(false) }
    var newCategory by rememberSaveable { mutableStateOf("") }
    var description by rememberSaveable { mutableStateOf("") }
    var amount by rememberSaveable { mutableStateOf("") }
    var expenseCurrencyCode by rememberSaveable { mutableStateOf(BusinessCurrency.code) }
    var expenseCurrencyExpanded by remember { mutableStateOf(false) }
    var expenseRateText by rememberSaveable { mutableStateOf("") }
    val supportedExpenseCurrencies = remember(BusinessCurrency.code) {
        (Currency.getAvailableCurrencies().asSequence()
            .filter { Money.isCompatibleWithLegacyCentStorage(it.currencyCode) }
            .map { it.currencyCode } + sequenceOf(BusinessCurrency.code))
            .distinct().sorted().toList()
    }
    var method by rememberSaveable { mutableStateOf("Efectivo") }
    var methodExpanded by remember { mutableStateOf(false) }
    var selectedBankAccountId by rememberSaveable { mutableStateOf("") }
    var bankAccountExpanded by remember { mutableStateOf(false) }
    var note by rememberSaveable { mutableStateOf("") }
    var formExpanded by rememberSaveable { mutableStateOf(false) }
    var busy by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    val scope = rememberCoroutineScope()
    CollapsibleEditorCard(
        "Registrar gasto",
        "Elige una categoría predefinida o crea las categorías adicionales que necesites.",
        formExpanded,
        { formExpanded = it }
    ) {
        Box {
            OutlinedButton(
                onClick = { categoryExpanded = true },
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(14.dp),
                colors = ButtonDefaults.outlinedButtonColors(contentColor = Blue)
            ) {
                Text("Categoría: $category", maxLines = 2, softWrap = true, textAlign = androidx.compose.ui.text.style.TextAlign.Center)
            }
            DropdownMenu(expanded = categoryExpanded, onDismissRequest = { categoryExpanded = false }) {
                categories.forEach { option ->
                    DropdownMenuItem(
                        text = { Text(option) },
                        onClick = {
                            category = option
                            categoryExpanded = false
                        }
                    )
                }
                DropdownMenuItem(
                    text = { Text("+ Crear otra categoría", color = Blue, fontWeight = FontWeight.Bold) },
                    onClick = {
                        categoryExpanded = false
                        newCategory = ""
                        showCreateCategory = true
                    }
                )
            }
        }
        Field("Descripción *", description, { description = it })
        Box {
            OutlinedButton(
                onClick = { expenseCurrencyExpanded = true },
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(14.dp),
                colors = ButtonDefaults.outlinedButtonColors(contentColor = Blue)
            ) { Text("Moneda del gasto: $expenseCurrencyCode", fontWeight = FontWeight.Bold) }
            DropdownMenu(expanded = expenseCurrencyExpanded, onDismissRequest = { expenseCurrencyExpanded = false }) {
                supportedExpenseCurrencies.forEach { code ->
                    DropdownMenuItem(
                        text = { Text("$code${if (code == BusinessCurrency.code) " · Moneda base" else ""}") },
                        onClick = {
                            expenseCurrencyCode = code
                            expenseRateText = ""
                            expenseCurrencyExpanded = false
                        }
                    )
                }
            }
        }
        val expenseCurrencySymbol = runCatching {
            Currency.getInstance(expenseCurrencyCode).getSymbol(Locale("es", "DO"))
        }.getOrDefault(expenseCurrencyCode)
        Field("Importe ($expenseCurrencySymbol) *", amount, { amount = it }, KeyboardType.Decimal)
        if (expenseCurrencyCode != BusinessCurrency.code) {
            Field(
                "Tasa · 1 $expenseCurrencyCode = ? ${BusinessCurrency.code}",
                expenseRateText,
                { expenseRateText = it },
                KeyboardType.Decimal
            )
            val preview = runCatching {
                val original = Money.amountFromDecimal(amount, expenseCurrencyCode)
                val rate = ExchangeRate.fromDecimal(
                    expenseCurrencyCode, BusinessCurrency.code, expenseRateText,
                    LocalDate.now().toString(), "Vista previa del gasto"
                )
                Money.convert(original, rate)
            }.getOrNull()
            if (preview != null) {
                Text(
                    "Se contabilizará: ${BusinessCurrency.code} ${Money.amountToDecimal(preview)}",
                    color = Green,
                    fontSize = 12.sp,
                    fontWeight = FontWeight.SemiBold
                )
            }
        }
        Box {
            OutlinedButton(onClick = { methodExpanded = true }, modifier = Modifier.fillMaxWidth(), shape = RoundedCornerShape(14.dp), colors = ButtonDefaults.outlinedButtonColors(contentColor = Blue)) {
                Text("Método de pago: $method", maxLines = 2, softWrap = true, textAlign = androidx.compose.ui.text.style.TextAlign.Center, overflow = TextOverflow.Ellipsis)
            }
            DropdownMenu(expanded = methodExpanded, onDismissRequest = { methodExpanded = false }) {
                listOf("Efectivo", "Transferencia").forEach { option ->
                    DropdownMenuItem(text = { Text(option) }, onClick = {
                        method = option
                        methodExpanded = false
                        if (option != "Transferencia") selectedBankAccountId = ""
                    })
                }
            }
        }
        if (method == "Transferencia") {
            val activeAccounts = bankAccounts.filter {
                it.active && it.currency == BusinessCurrency.code
            }
            val selectedAccount = activeAccounts.firstOrNull { it.id == selectedBankAccountId }
            OutlinedButton(
                onClick = { bankAccountExpanded = true },
                enabled = activeAccounts.isNotEmpty(),
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(14.dp),
                colors = ButtonDefaults.outlinedButtonColors(contentColor = Blue)
            ) {
                Text(
                    selectedAccount?.let {
                        "Cuenta bancaria: ${it.bankName} · ${it.accountName} · ${it.currency}"
                    } ?: "Seleccionar cuenta bancaria para el gasto",
                    maxLines = 2,
                    softWrap = true,
                    textAlign = androidx.compose.ui.text.style.TextAlign.Center,
                    overflow = TextOverflow.Ellipsis
                )
            }
            DropdownMenu(
                expanded = bankAccountExpanded,
                onDismissRequest = { bankAccountExpanded = false }
            ) {
                activeAccounts.forEach { account ->
                    DropdownMenuItem(
                        text = { Text("${account.bankName} · ${account.accountName} · ${account.currency}") },
                        onClick = {
                            selectedBankAccountId = account.id
                            bankAccountExpanded = false
                        }
                    )
                }
            }
            if (activeAccounts.isEmpty()) {
                Text(
                    "Registra una cuenta bancaria activa en ${BusinessCurrency.code} para pagar este gasto por transferencia.",
                    color = Gold,
                    fontSize = 12.sp
                )
            }
        }
        Field("Nota", note, { note = it })
        if (error != null) Text(error!!, color = Red, fontSize = 13.sp, lineHeight = 18.sp)
        Button(
            enabled = description.isNotBlank() && amount.isNotBlank() && !busy &&
                (expenseCurrencyCode == BusinessCurrency.code || expenseRateText.isNotBlank()) &&
                (method != "Transferencia" || bankAccounts.any { it.active && it.currency == BusinessCurrency.code && it.id == selectedBankAccountId }),
            onClick = {
            busy = true
            error = null
            scope.launch {
                try {
                    save(
                        operationId, category, description, amount, method, note,
                        expenseCurrencyCode, expenseRateText,
                        selectedBankAccountId.takeIf { method == "Transferencia" }
                    )
                    operationId = UUID.randomUUID().toString()
                    category = DEFAULT_EXPENSE_CATEGORIES.first()
                    description = ""
                    amount = ""
                    expenseCurrencyCode = BusinessCurrency.code
                    expenseRateText = ""
                    method = "Efectivo"
                    selectedBankAccountId = ""
                    note = ""
                    formExpanded = false
                } catch (cancelled: kotlinx.coroutines.CancellationException) { throw cancelled }
                catch (e: Exception) { error = e.message ?: "No se pudo registrar el gasto." }
                finally { busy = false }
            }
        }, modifier = Modifier.fillMaxWidth(), shape = RoundedCornerShape(14.dp), colors = ButtonDefaults.buttonColors(containerColor = Blue)) { Text(if (busy) "Guardando…" else "Registrar gasto", fontWeight = FontWeight.Bold) }
    }
    if (showCreateCategory) {
        AlertDialog(
            onDismissRequest = { showCreateCategory = false },
            title = { Text("Nueva categoría de gasto") },
            text = {
                OutlinedTextField(
                    value = newCategory,
                    onValueChange = { newCategory = it.take(50) },
                    label = { Text("Nombre de la categoría") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
            },
            confirmButton = {
                TextButton(
                    enabled = newCategory.trim().isNotEmpty() &&
                        categories.none { it.equals(newCategory.trim(), ignoreCase = true) },
                    onClick = {
                        val normalized = newCategory.trim()
                        val updated = (customCategories + normalized).distinctBy { it.lowercase(Locale.ROOT) }.sorted()
                        preferences.edit().putStringSet(EXPENSE_CUSTOM_CATEGORIES_KEY, updated.toSet()).apply()
                        customCategories = updated
                        category = normalized
                        showCreateCategory = false
                        newCategory = ""
                    }
                ) { Text("Crear", color = Blue) }
            },
            dismissButton = {
                TextButton(onClick = { showCreateCategory = false }) { Text("Cancelar") }
            },
            containerColor = Color(0xFF101D3A),
            titleContentColor = Color.White,
            textContentColor = Color(0xFFC2D5EE)
        )
    }
}

@Composable
private fun CollapsibleEditorCard(
    title: String,
    description: String,
    expanded: Boolean,
    onExpandedChange: (Boolean) -> Unit,
    content: @Composable ColumnScope.() -> Unit
) {
    EditorCard(title) {
        if (expanded) {
            content()
            TextButton(
                onClick = { onExpandedChange(false) },
                modifier = Modifier.align(Alignment.End),
                colors = ButtonDefaults.textButtonColors(contentColor = Blue)
            ) { Text("Ocultar formulario") }
        } else {
            Text(description, color = Muted, fontSize = 13.sp, lineHeight = 19.sp)
            OutlinedButton(
                onClick = { onExpandedChange(true) },
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(14.dp),
                colors = ButtonDefaults.outlinedButtonColors(contentColor = Color(0xFF08DFFF))
            ) { Text("Abrir formulario", fontWeight = FontWeight.Bold) }
        }
    }
}

@Composable
private fun EditorCard(title: String, maxWidth: Dp = 760.dp, content: @Composable ColumnScope.() -> Unit) {
    val normalizedTitle = title.lowercase(Locale.ROOT)
    val accent = when {
        "venta" in normalizedTitle -> Blue
        "compra" in normalizedTitle || "proveedor" in normalizedTitle -> Gold
        "producto" in normalizedTitle || "inventario" in normalizedTitle -> Color(0xFF35D4C5)
        "cliente" in normalizedTitle -> Color(0xFFFFB45C)
        "gasto" in normalizedTitle || "pago" in normalizedTitle || "abono" in normalizedTitle -> Color(0xFFFFA86B)
        "producción" in normalizedTitle || "lote" in normalizedTitle -> Gold
        "devolución" in normalizedTitle || "devolucion" in normalizedTitle -> Blue
        else -> Color(0xFFB58AFF)
    }
    val symbol = when {
        "venta" in normalizedTitle -> Icons.Filled.AddShoppingCart
        "compra" in normalizedTitle || "proveedor" in normalizedTitle -> Icons.Filled.ShoppingBag
        "producto" in normalizedTitle || "inventario" in normalizedTitle -> Icons.Filled.Inventory
        "cliente" in normalizedTitle -> Icons.Filled.People
        "gasto" in normalizedTitle -> Icons.Filled.ReceiptLong
        "pago" in normalizedTitle || "abono" in normalizedTitle -> Icons.Filled.Payment
        "producción" in normalizedTitle || "lote" in normalizedTitle -> Icons.Filled.Build
        "devolución" in normalizedTitle || "devolucion" in normalizedTitle -> Icons.Filled.Refresh
        else -> Icons.Filled.Edit
    }
    Box(
        modifier = Modifier.fillMaxWidth(),
        contentAlignment = Alignment.TopCenter
    ) {
        Card(
            modifier = Modifier.fillMaxWidth().widthIn(max = maxWidth),
            shape = RoundedCornerShape(20.dp),
            colors = CardDefaults.cardColors(containerColor = Panel),
            border = androidx.compose.foundation.BorderStroke(1.dp, accent.copy(alpha = 0.78f)),
            elevation = CardDefaults.cardElevation(defaultElevation = 9.dp, pressedElevation = 12.dp)
        ) {
            Column(
                Modifier.fillMaxWidth()
                    .background(
                        androidx.compose.ui.graphics.Brush.linearGradient(
                            listOf(accent.copy(alpha = 0.22f), Color(0xFF14506A), Color(0xFF102947), Color(0xFF171B43), Color(0xFF30204F).copy(alpha = 0.94f))
                        )
                    )
                    .padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(11.dp),
                content = {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(9.dp)
                    ) {
                        Box(
                            Modifier.size(36.dp).background(accent.copy(alpha = 0.17f), RoundedCornerShape(11.dp)),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(symbol, contentDescription = null, tint = accent, modifier = Modifier.size(20.dp))
                        }
                        Text(title, modifier = Modifier.weight(1f), color = Color.White, fontWeight = FontWeight.ExtraBold, fontSize = 18.sp, maxLines = 2, lineHeight = 21.sp, overflow = TextOverflow.Ellipsis)
                    }
                    content()
                }
            )
        }
    }
}

@Composable
private fun DialogField(
    value: String,
    change: (String) -> Unit,
    label: String,
    keyboardType: KeyboardType = KeyboardType.Text,
    singleLine: Boolean = true,
    minLines: Int = 1
) {
    OutlinedTextField(
        value = value,
        onValueChange = change,
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(14.dp),
        label = { Text(label, maxLines = 2, softWrap = true, overflow = TextOverflow.Ellipsis) },
        singleLine = singleLine,
        minLines = minLines,
        keyboardOptions = KeyboardOptions(keyboardType = keyboardType),
        colors = androidx.compose.material3.TextFieldDefaults.colors(
            focusedTextColor = Color.White,
            unfocusedTextColor = Color.White,
            focusedLabelColor = Color(0xFF08DFFF),
            unfocusedLabelColor = Muted,
            focusedIndicatorColor = Color(0xFF08DFFF),
            unfocusedIndicatorColor = Color(0xFF39758A).copy(alpha = 0.78f),
            cursorColor = Color(0xFF08DFFF),
            focusedContainerColor = Color(0xFF123B50),
            unfocusedContainerColor = Color(0xFF0B2940)
        )
    )
}

@Composable
private fun Field(label: String, value: String, change: (String) -> Unit, type: KeyboardType = KeyboardType.Text) {
    OutlinedTextField(
        value = value,
        onValueChange = change,
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(14.dp),
        label = { Text(label, maxLines = 2, softWrap = true, overflow = TextOverflow.Ellipsis) },
        singleLine = true,
        keyboardOptions = KeyboardOptions(keyboardType = type),
        colors = androidx.compose.material3.TextFieldDefaults.colors(
            focusedTextColor = Color.White,
            unfocusedTextColor = Color.White,
            focusedLabelColor = Color(0xFF08DFFF),
            unfocusedLabelColor = Muted,
            focusedIndicatorColor = Color(0xFF08DFFF),
            unfocusedIndicatorColor = Color(0xFF39758A).copy(alpha = 0.78f),
            cursorColor = Color(0xFF08DFFF),
            focusedContainerColor = Color(0xFF123B50),
            unfocusedContainerColor = Color(0xFF0B2940)
        )
    )
}

@Composable
private fun ModuleShortcut(label: String, symbol: ImageVector, modifier: Modifier = Modifier, onClick: () -> Unit) {
    val interactionSource = remember { MutableInteractionSource() }
    val pressed by interactionSource.collectIsPressedAsState()
    val scale by animateFloatAsState(
        targetValue = if (pressed) 0.94f else 1f,
        animationSpec = spring(dampingRatio = 0.58f, stiffness = 430f),
        label = "module-card-press"
    )
    val haptic = LocalHapticFeedback.current
    val accent = when (label) {
        "Nueva venta", "Ventas" -> Color(0xFF29C7F2)
        "Nueva compra", "Compras" -> Color(0xFFB18CFF)
        "Servicios" -> Color(0xFFB18CFF)
        "Agenda" -> Color(0xFF16D9FF)
        "Producción propia" -> Color(0xFFFF8B62)
        "Reportes" -> Color(0xFF7898FF)
        "Clientes" -> Color(0xFFFFB45C)
        "Proveedores" -> Color(0xFF45D6A4)
        "Productos", "Inventario" -> Color(0xFF35D4C5)
        "Configuración", "Ajustes" -> Color(0xFFB58AFF)
        "Por cobrar" -> Color(0xFF42D99A)
        "Por pagar" -> Color(0xFFFF8A75)
        "Gastos" -> Color(0xFFFFC15A)
        "Devoluciones", "Devoluciones a proveedor" -> Color(0xFF72A7FF)
        "Flujo de efectivo" -> Color(0xFF54C7FF)
        else -> Blue
    }
    Surface(
        onClick = {
            haptic.performHapticFeedback(HapticFeedbackType.LongPress)
            onClick()
        },
        modifier = modifier.heightIn(min = 104.dp).graphicsLayer {
            scaleX = scale
            scaleY = scale
        },
        interactionSource = interactionSource,
        shape = RoundedCornerShape(18.dp),
        color = Color(0xFF081A34),
        shadowElevation = if (pressed) 14.dp else 7.dp,
        border = androidx.compose.foundation.BorderStroke(
            width = if (pressed) 2.dp else 1.dp,
            color = accent.copy(alpha = if (pressed) 1f else 0.82f)
        )
    ) {
        Column(
            modifier = Modifier.fillMaxSize().background(
                androidx.compose.ui.graphics.Brush.linearGradient(
                    listOf(accent.copy(alpha = 0.28f), Color(0xFF0A1A39), Color(0xFF050D22))
                )
            ).padding(horizontal = 6.dp, vertical = 12.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Box(
                Modifier.size(42.dp).background(
                    androidx.compose.ui.graphics.Brush.linearGradient(
                        listOf(accent.copy(alpha = 0.42f), accent.copy(alpha = 0.12f), Color(0xFF07152D))
                    ),
                    RoundedCornerShape(14.dp)
                ),
                contentAlignment = Alignment.Center
            ) {
                Icon(symbol, contentDescription = null, tint = accent, modifier = Modifier.size(25.dp))
            }
            Text(
                label,
                color = Color.White,
                fontSize = 12.sp,
                lineHeight = 15.sp,
                fontWeight = FontWeight.Bold,
                maxLines = 2,
                textAlign = androidx.compose.ui.text.style.TextAlign.Center
            )
        }
    }
}


@Composable
private fun PrimordiaSynFinancialChart(months: List<String>, sales: List<Long>, purchases: List<Long>) {
    val maxMagnitude = (sales + purchases).maxOfOrNull { kotlin.math.abs(it.toDouble()) }?.coerceAtLeast(1.0) ?: 1.0
    val chartHeight = (LocalConfiguration.current.screenWidthDp.dp * 0.18f).coerceIn(140.dp, 220.dp)
    androidx.compose.foundation.Canvas(Modifier.fillMaxWidth().height(chartHeight)) {
        val left = 12.dp.toPx()
        val right = size.width - 10.dp.toPx()
        val top = 12.dp.toPx()
        val bottom = size.height - 12.dp.toPx()
        val centerY = (top + bottom) / 2f
        repeat(5) { index ->
            val y = top + (bottom - top) * index / 4f
            drawLine(
                if (index == 2) Color.White.copy(alpha = 0.42f) else Color.White.copy(alpha = 0.13f),
                androidx.compose.ui.geometry.Offset(left, y),
                androidx.compose.ui.geometry.Offset(right, y),
                strokeWidth = if (index == 2) 1.5.dp.toPx() else 1.dp.toPx()
            )
        }
        fun point(index: Int, value: Long): androidx.compose.ui.geometry.Offset {
            val x = if (months.size <= 1) (left + right) / 2f else left + (right - left) * index / (months.size - 1).toFloat()
            val halfHeight = (bottom - top) / 2f
            val y = centerY - halfHeight * (value.toDouble() / maxMagnitude).toFloat()
            return androidx.compose.ui.geometry.Offset(x, y.coerceIn(top, bottom))
        }
        fun drawSeries(values: List<Long>, color: Color) {
            if (values.isEmpty()) return
            val path = androidx.compose.ui.graphics.Path()
            values.forEachIndexed { index, value ->
                val p = point(index, value)
                if (index == 0) path.moveTo(p.x, p.y) else path.lineTo(p.x, p.y)
            }
            drawPath(path, color, style = androidx.compose.ui.graphics.drawscope.Stroke(width = 3.dp.toPx(), cap = androidx.compose.ui.graphics.StrokeCap.Round))
            values.forEachIndexed { index, value -> drawCircle(color, radius = 3.5.dp.toPx(), center = point(index, value)) }
        }
        drawSeries(sales, Color(0xFF39D9F2))
        drawSeries(purchases, Gold)
    }
    val monthLabels = listOf("ene", "feb", "mar", "abr", "may", "jun", "jul", "ago", "sep", "oct", "nov", "dic")
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
        months.forEach { month ->
            val monthNumber = month.substringAfter("-", "").toIntOrNull()?.coerceIn(1, 12)
            val label = monthNumber?.let { monthLabels[it - 1] } ?: month
            Text(label, color = Color(0xFFC2D5EE), fontSize = 11.sp, fontWeight = FontWeight.SemiBold)
        }
    }
}


@Composable
private fun ServicesCatalogScreen(dao: GestionProDao, refreshKey: Int, onChanged: () -> Unit) {
    val scope = rememberCoroutineScope()
    val serviceFieldColors = androidx.compose.material3.TextFieldDefaults.colors(
        focusedTextColor = Color.White,
        unfocusedTextColor = Color.White,
        focusedLabelColor = Color(0xFF08DFFF),
        unfocusedLabelColor = Color(0xFFB9C9E8),
        focusedIndicatorColor = Color(0xFF08DFFF),
        unfocusedIndicatorColor = Color(0xFF39758A).copy(alpha = 0.78f),
        cursorColor = Color(0xFF08DFFF),
        focusedContainerColor = Color(0xFF123B50),
        unfocusedContainerColor = Color(0xFF0B2940)
    )
    var services by remember { mutableStateOf(emptyList<ServiceEntity>()) }
    var categories by remember { mutableStateOf(emptyList<ServiceCategoryEntity>()) }
    var includeArchived by rememberSaveable { mutableStateOf(false) }
    var search by rememberSaveable { mutableStateOf("") }
    var editingService by remember { mutableStateOf<ServiceEntity?>(null) }
    var showServiceEditor by remember { mutableStateOf(false) }
    var editingCategory by remember { mutableStateOf<ServiceCategoryEntity?>(null) }
    var showCategoryEditor by remember { mutableStateOf(false) }
    var serviceName by rememberSaveable { mutableStateOf("") }
    var serviceDescription by rememberSaveable { mutableStateOf("") }
    var servicePrice by rememberSaveable { mutableStateOf("") }
    var serviceCost by rememberSaveable { mutableStateOf("") }
    var serviceDuration by rememberSaveable { mutableStateOf("") }
    var selectedCategoryId by rememberSaveable { mutableStateOf<String?>(null) }
    var categoryName by rememberSaveable { mutableStateOf("") }
    var categoryDescription by rememberSaveable { mutableStateOf("") }
    var categoryMenuExpanded by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    var notice by remember { mutableStateOf<String?>(null) }

    LaunchedEffect(refreshKey, includeArchived) {
        try {
            val loaded = withContext(Dispatchers.IO) { dao.allServices() to dao.allServiceCategories() }
            services = if (includeArchived) loaded.first else loaded.first.filter { it.active }
            categories = if (includeArchived) loaded.second else loaded.second.filter { it.active }
        } catch (cancelled: CancellationException) { throw cancelled }
        catch (failure: Exception) { error = failure.message ?: "No se pudo cargar el catálogo de servicios." }
    }

    fun startNewService() {
        editingService = null
        serviceName = ""
        serviceDescription = ""
        servicePrice = ""
        serviceCost = ""
        serviceDuration = ""
        selectedCategoryId = categories.firstOrNull { it.active }?.id
        showServiceEditor = true
    }

    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(14.dp)) {
        Card(
            colors = CardDefaults.cardColors(containerColor = Panel),
            shape = RoundedCornerShape(22.dp),
            border = androidx.compose.foundation.BorderStroke(1.dp, Color(0xFFB18CFF).copy(alpha = 0.65f))
        ) {
            Column(Modifier.fillMaxWidth().background(Brush.linearGradient(listOf(Color(0xFF17234A), Color(0xFF111A38), Color(0xFF24183F)))).padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text("Catálogo de servicios", color = Color.White, fontSize = 21.sp, fontWeight = FontWeight.ExtraBold)
                Text("Administra los servicios de tu negocio, sus precios y categorías. Los servicios no descuentan inventario.", color = Muted, fontSize = 13.sp)
                FlowRow(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Button(onClick = { startNewService() }, enabled = categories.any { it.active }, colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF9B7BFF), contentColor = Color.White)) {
                        Icon(Icons.Filled.Add, null); Spacer(Modifier.width(5.dp)); Text("Nuevo servicio", maxLines = 2, softWrap = true)
                    }
                    OutlinedButton(onClick = { editingCategory = null; categoryName = ""; categoryDescription = ""; showCategoryEditor = true }) {
                        Icon(Icons.Filled.Category, null); Spacer(Modifier.width(5.dp)); Text("Categorías", maxLines = 2, softWrap = true)
                    }
                }
                if (categories.none { it.active }) Text("Crea primero una categoría para comenzar a registrar servicios.", color = Gold, fontSize = 12.sp)
            }
        }
        if (notice != null) Text(notice!!, color = Green, fontSize = 13.sp)
        if (error != null) Text(error!!, color = Red, fontSize = 13.sp)
        OutlinedTextField(search, { search = it }, modifier = Modifier.fillMaxWidth(), shape = RoundedCornerShape(14.dp), colors = serviceFieldColors, label = { Text("Buscar servicio o categoría") }, leadingIcon = { Icon(Icons.Filled.Search, null) }, singleLine = true)
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween) {
            Text("${services.size} servicios", color = Color.White, fontWeight = FontWeight.Bold)
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("Incluir archivados", color = Muted, fontSize = 12.sp)
                Switch(checked = includeArchived, onCheckedChange = { includeArchived = it })
            }
        }
        val visibleServices = services.filter { search.isBlank() || it.name.contains(search, true) || it.category.contains(search, true) || it.description.contains(search, true) }
        if (visibleServices.isEmpty()) {
            val emptyTitle = when {
                services.isEmpty() -> "Todavía no hay servicios"
                search.isNotBlank() -> "Sin coincidencias"
                else -> "No hay servicios visibles"
            }
            val emptyDescription = when {
                services.isEmpty() -> "Crea tu catálogo personalizado y organiza los servicios por categorías."
                search.isNotBlank() -> "No hay servicios que coincidan con «$search». Prueba con otro nombre o categoría."
                else -> "Puede que los servicios estén archivados. Activa «Incluir archivados» para verlos."
            }
            PanelCard(emptyTitle, emptyDescription)
        }
        visibleServices.forEach { service ->
            val categoryLabel = categories.firstOrNull { it.id == service.categoryId }?.name ?: service.category
            Card(colors = CardDefaults.cardColors(containerColor = Color.Transparent), shape = RoundedCornerShape(18.dp), border = androidx.compose.foundation.BorderStroke(1.dp, Color(0xFF9B70FF).copy(alpha = 0.58f)), elevation = CardDefaults.cardElevation(defaultElevation = 6.dp)) {
                Column(Modifier.fillMaxWidth().background(Brush.linearGradient(listOf(Color(0xFF30224F), Color(0xFF172744), Color(0xFF103343)))).padding(14.dp), verticalArrangement = Arrangement.spacedBy(7.dp)) {
                    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                            Text(service.name, color = Color.White, fontWeight = FontWeight.Bold, fontSize = 16.sp)
                            Text(categoryLabel, color = Color(0xFFC4AEFF), fontSize = 12.sp)
                        }
                        Text(money(service.priceCents), color = Green, fontWeight = FontWeight.ExtraBold, fontSize = 16.sp)
                    }
                    if (service.description.isNotBlank()) Text(service.description, color = Muted, fontSize = 13.sp)
                    Text(if (service.durationMinutes > 0) "Duración: ${service.durationMinutes} min" else "Precio configurable al facturar", color = Muted, fontSize = 12.sp)
                    Text("Costo estimado: ${service.estimatedCostCents?.let(::money) ?: "No definido"}", color = Muted, fontSize = 12.sp)
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                        TextButton(onClick = {
                            editingService = service
                            serviceName = service.name
                            serviceDescription = service.description
                            servicePrice = BigDecimal.valueOf(service.priceCents, 2).toPlainString()
                            serviceCost = service.estimatedCostCents?.let { BigDecimal.valueOf(it, 2).toPlainString() } ?: ""
                            serviceDuration = if (service.durationMinutes > 0) service.durationMinutes.toString() else ""
                            selectedCategoryId = service.categoryId ?: categories.firstOrNull { it.name.equals(service.category, true) }?.id
                            showServiceEditor = true
                        }) { Text("Editar", color = Blue) }
                        TextButton(onClick = {
                            scope.launch {
                                try {
                                    withContext(Dispatchers.IO) { dao.setServiceActive(service.id, !service.active, LocalDateTime.now().toString()) }
                                    notice = if (service.active) "Servicio archivado. Las operaciones históricas se conservan." else "Servicio reactivado."
                                    error = null
                                    onChanged()
                                } catch (failure: Exception) { error = failure.message ?: "No se pudo actualizar el servicio." }
                            }
                        }) { Text(if (service.active) "Archivar" else "Reactivar", color = if (service.active) Gold else Green) }
                    }
                }
            }
        }
        HorizontalDivider(color = Blue.copy(alpha = 0.25f))
        Text("Categorías del negocio", color = Color.White, fontSize = 17.sp, fontWeight = FontWeight.Bold)
        categories.forEach { category ->
            Row(Modifier.fillMaxWidth().background(Brush.linearGradient(listOf(Color(0xFF153B5D), Color(0xFF172747), Color(0xFF251B45))), RoundedCornerShape(14.dp)).border(1.dp, Color(0xFF08DFFF).copy(alpha = 0.28f), RoundedCornerShape(14.dp)).padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text(category.name, color = Color.White, fontWeight = FontWeight.SemiBold)
                    if (category.description.isNotBlank()) Text(category.description, color = Muted, fontSize = 12.sp)
                }
                TextButton(onClick = { editingCategory = category; categoryName = category.name; categoryDescription = category.description; showCategoryEditor = true }) { Text("Editar", color = Blue) }
                TextButton(onClick = {
                    scope.launch {
                        try {
                            withContext(Dispatchers.IO) { dao.setServiceCategoryActive(category.id, !category.active, LocalDateTime.now().toString()) }
                            notice = if (category.active) "Categoría archivada; los servicios históricos se conservan." else "Categoría reactivada."
                            error = null
                            onChanged()
                        } catch (failure: Exception) { error = failure.message ?: "No se pudo actualizar la categoría." }
                    }
                }) { Text(if (category.active) "Archivar" else "Reactivar", color = if (category.active) Gold else Green) }
            }
        }
    }

    if (showServiceEditor) {
        AlertDialog(
            onDismissRequest = { showServiceEditor = false },
            shape = RoundedCornerShape(22.dp),
            containerColor = Color(0xFF101D3A),
            titleContentColor = Color.White,
            textContentColor = Color(0xFFC2D5EE),
            title = { Text(if (editingService == null) "Crear servicio" else "Editar servicio") },
            text = {
                Column(Modifier.fillMaxWidth().background(Brush.linearGradient(listOf(Color(0xFF153B5D), Color(0xFF172747), Color(0xFF251B45))), RoundedCornerShape(16.dp)).padding(12.dp).heightIn(max = (LocalConfiguration.current.screenHeightDp * 0.42f).coerceIn(180f, 520f).dp).verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(9.dp)) {
                    OutlinedTextField(serviceName, { serviceName = it }, modifier = Modifier.fillMaxWidth(), shape = RoundedCornerShape(14.dp), colors = serviceFieldColors, label = { Text("Nombre del servicio") }, singleLine = true)
                    Box {
                        OutlinedButton(onClick = { categoryMenuExpanded = true }, modifier = Modifier.fillMaxWidth()) { Text(categories.firstOrNull { it.id == selectedCategoryId }?.name ?: "Seleccionar categoría") }
                        DropdownMenu(expanded = categoryMenuExpanded, onDismissRequest = { categoryMenuExpanded = false }) {
                            categories.filter { it.active }.forEach { category ->
                                DropdownMenuItem(text = { Text(category.name) }, onClick = { selectedCategoryId = category.id; categoryMenuExpanded = false })
                            }
                        }
                    }
                    OutlinedTextField(serviceDescription, { serviceDescription = it }, modifier = Modifier.fillMaxWidth(), shape = RoundedCornerShape(14.dp), colors = serviceFieldColors, label = { Text("Descripción") }, minLines = 2)
                    OutlinedTextField(servicePrice, { servicePrice = it }, modifier = Modifier.fillMaxWidth(), shape = RoundedCornerShape(14.dp), colors = serviceFieldColors, label = { Text("Precio base del servicio") }, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal), singleLine = true)
                    OutlinedTextField(serviceCost, { serviceCost = it }, modifier = Modifier.fillMaxWidth(), shape = RoundedCornerShape(14.dp), colors = serviceFieldColors, label = { Text("Costo estimado del servicio (opcional)", maxLines = 2, softWrap = true, overflow = TextOverflow.Ellipsis) }, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal), singleLine = true)
                    OutlinedTextField(serviceDuration, { serviceDuration = it.filter(Char::isDigit).take(4) }, modifier = Modifier.fillMaxWidth(), shape = RoundedCornerShape(14.dp), colors = serviceFieldColors, label = { Text("Duración en minutos (opcional)") }, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number), singleLine = true)
                }
            },
            confirmButton = {
                TextButton(colors = ButtonDefaults.textButtonColors(contentColor = Color(0xFF08DFFF)), onClick = {
                    scope.launch {
                        try {
                            val cleanName = serviceName.trim()
                            require(cleanName.isNotEmpty()) { "Escribe el nombre del servicio." }
                            val category = categories.firstOrNull { it.id == selectedCategoryId && it.active } ?: throw IllegalArgumentException("Selecciona una categoría activa.")
                            fun parseAmount(raw: String, required: Boolean): Long? {
                                if (raw.isBlank()) { require(!required) { "Indica el precio de venta." }; return null }
                                val value = BigDecimal(raw.trim().replace(",", ".")).movePointRight(2).setScale(0, RoundingMode.HALF_UP).longValueExact()
                                require(value >= 0L) { "Los importes no pueden ser negativos." }
                                return value
                            }
                            val price = parseAmount(servicePrice, true)!!
                            val estimatedCost = parseAmount(serviceCost, false)
                            val now = LocalDateTime.now().toString()
                            withContext(Dispatchers.IO) {
                                val current = editingService
                                if (current == null) dao.insertService(ServiceEntity(UUID.randomUUID().toString(), cleanName, category.name, serviceDescription.trim(), price, estimatedCost, serviceDuration.toIntOrNull() ?: 0, true, now, now, category.id))
                                else dao.updateService(current.id, cleanName, category.name, category.id, serviceDescription.trim(), price, estimatedCost, serviceDuration.toIntOrNull() ?: 0, now)
                            }
                            showServiceEditor = false
                            notice = if (editingService == null) "Servicio agregado al catálogo." else "Servicio actualizado. Las facturas anteriores mantienen sus datos."
                            error = null
                            onChanged()
                        } catch (cancelled: CancellationException) { throw cancelled }
                        catch (failure: Exception) { error = failure.message ?: "No se pudo guardar el servicio." }
                    }
                }) { Text("Guardar") }
            },
            dismissButton = { TextButton(onClick = { showServiceEditor = false }, colors = ButtonDefaults.textButtonColors(contentColor = Color(0xFFB9C9E8))) { Text("Cancelar") } }
        )
    }

    if (showCategoryEditor) {
        AlertDialog(
            onDismissRequest = { showCategoryEditor = false },
            shape = RoundedCornerShape(22.dp),
            containerColor = Color(0xFF101D3A),
            titleContentColor = Color.White,
            textContentColor = Color(0xFFC2D5EE),
            title = { Text(if (editingCategory == null) "Nueva categoría" else "Editar categoría") },
            text = {
                Column(Modifier.fillMaxWidth().background(Brush.linearGradient(listOf(Color(0xFF153B5D), Color(0xFF172747), Color(0xFF251B45))), RoundedCornerShape(16.dp)).padding(12.dp).heightIn(max = (LocalConfiguration.current.screenHeightDp * 0.42f).coerceIn(180f, 520f).dp).verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(9.dp)) {
                    OutlinedTextField(categoryName, { categoryName = it }, modifier = Modifier.fillMaxWidth(), shape = RoundedCornerShape(14.dp), colors = serviceFieldColors, label = { Text("Nombre de categoría") }, singleLine = true)
                    OutlinedTextField(categoryDescription, { categoryDescription = it }, modifier = Modifier.fillMaxWidth(), shape = RoundedCornerShape(14.dp), colors = serviceFieldColors, label = { Text("Descripción (opcional)") }, minLines = 2)
                }
            },
            confirmButton = {
                TextButton(colors = ButtonDefaults.textButtonColors(contentColor = Color(0xFF08DFFF)), onClick = {
                    scope.launch {
                        try {
                            val cleanName = categoryName.trim()
                            require(cleanName.isNotEmpty()) { "Escribe el nombre de la categoría." }
                            val now = LocalDateTime.now().toString()
                            withContext(Dispatchers.IO) {
                                val current = editingCategory
                                if (current == null) dao.insertServiceCategory(ServiceCategoryEntity(UUID.randomUUID().toString(), cleanName, categoryDescription.trim(), true, now, now))
                                else {
                                    dao.updateServiceCategory(current.id, cleanName, categoryDescription.trim(), now)
                                    dao.updateServicesCategoryLabel(current.id, cleanName)
                                }
                            }
                            showCategoryEditor = false
                            notice = if (editingCategory == null) "Categoría creada." else "Categoría actualizada."
                            error = null
                            onChanged()
                        } catch (cancelled: CancellationException) { throw cancelled }
                        catch (failure: Exception) { error = failure.message ?: "No se pudo guardar la categoría. Verifica que no exista otra con el mismo nombre." }
                    }
                }) { Text("Guardar") }
            },
            dismissButton = { TextButton(onClick = { showCategoryEditor = false }, colors = ButtonDefaults.textButtonColors(contentColor = Color(0xFFB9C9E8))) { Text("Cancelar") } }
        )
    }
}

@Composable
private fun PendingManagementCard(
    title: String,
    amount: Long,
    destination: Section,
    overdue: Long,
    upcoming: Long,
    modifier: Modifier = Modifier,
    onClick: () -> Unit
) {
    val accent = if (destination == Section.RECEIVABLES) Green else Gold
    val icon = if (destination == Section.RECEIVABLES) Icons.Filled.AttachMoney else Icons.Filled.Payment
    Surface(
        onClick = onClick,
        modifier = modifier,
        shape = RoundedCornerShape(17.dp),
        color = Color.Transparent,
        border = androidx.compose.foundation.BorderStroke(1.dp, accent.copy(alpha = 0.42f)),
        shadowElevation = 3.dp
    ) {
        Column(
            Modifier.fillMaxWidth()
                .background(
                    Brush.linearGradient(
                        listOf(accent.copy(alpha = 0.18f), Color(0xFF102747), Color(0xFF0A1730))
                    )
                )
                .padding(horizontal = 13.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(9.dp)
        ) {
            Row(
                Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(9.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Box(
                    Modifier.size(32.dp).background(accent.copy(alpha = 0.16f), RoundedCornerShape(10.dp)),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(icon, contentDescription = null, tint = accent, modifier = Modifier.size(19.dp))
                }
                Text(
                    title,
                    modifier = Modifier.weight(1f),
                    color = Color.White,
                    fontSize = 13.sp,
                    fontWeight = FontWeight.Bold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    money(amount),
                    color = accent,
                    fontSize = 16.sp,
                    fontWeight = FontWeight.ExtraBold,
                    maxLines = 1,
                    softWrap = false
                )
            }
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(
                    "Vencido  ${money(overdue)}",
                    color = if (overdue > 0L) Red else Muted,
                    fontSize = 10.sp,
                    modifier = Modifier.weight(1f),
                    maxLines = 1,
                    softWrap = false
                )
                Text(
                    "Por vencer  ${money(upcoming)}",
                    color = Blue,
                    fontSize = 10.sp,
                    modifier = Modifier.weight(1f),
                    maxLines = 1,
                    softWrap = false
                )
                Text("›", color = accent, fontSize = 19.sp, fontWeight = FontWeight.Bold)
            }
        }
    }
}

private fun sectionAccentColor(section: Section): Color = when (section) {
    Section.HOME -> Color(0xFF58A6FF)
    Section.SALES -> Color(0xFF29C7F2)
    Section.PURCHASES -> Color(0xFFB18CFF)
    Section.PRODUCTS -> Color(0xFF35D4C5)
    Section.SERVICES -> Color(0xFFB18CFF)
    Section.AGENDA -> Color(0xFF16D9FF)
    Section.CUSTOMERS -> Color(0xFFFFB45C)
    Section.SUPPLIERS -> Color(0xFF45D6A4)
    Section.RECEIVABLES -> Color(0xFF42D99A)
    Section.PAYABLES -> Color(0xFFFF8A75)
    Section.EXPENSES -> Color(0xFFFFC15A)
    Section.CASH_FLOW -> Color(0xFF54C7FF)
    Section.REPORTS -> Color(0xFF7898FF)
    Section.BUSINESS_PROFILE -> Color(0xFFB58AFF)
    Section.PRODUCTION -> Color(0xFFFF8B62)
    Section.RETURNS, Section.PURCHASE_RETURNS -> Color(0xFF72A7FF)
    Section.HELP -> Color(0xFF8FD3FF)
}

@Composable
private fun PrimordiaSynSidebar(selected: Section, showProduction: Boolean, showServices: Boolean, showAgenda: Boolean, onSelect: (Section) -> Unit) {
    val availableWidth = LocalConfiguration.current.screenWidthDp
    val sidebarWidth = when {
        availableWidth < 1100 -> 220.dp
        availableWidth < 1400 -> 240.dp
        else -> 260.dp
    }
    val entries = listOf(
        Triple("Inicio", Icons.Filled.Home, Section.HOME),
        Triple("Ventas", Icons.Filled.ShoppingCart, Section.SALES),
        Triple("Compras", Icons.Filled.ShoppingBag, Section.PURCHASES),
        Triple("Reportes", Icons.Filled.Assessment, Section.REPORTS),
        Triple("Clientes", Icons.Filled.People, Section.CUSTOMERS),
        Triple("Inventario", Icons.Filled.Inventory, Section.PRODUCTS),
        Triple("Servicios", Icons.Filled.Build, Section.SERVICES),
        Triple("Agenda", Icons.Filled.Event, Section.AGENDA),
        Triple("Proveedores", Icons.Filled.Store, Section.SUPPLIERS),
        Triple("Por cobrar", Icons.Filled.AttachMoney, Section.RECEIVABLES),
        Triple("Por pagar", Icons.Filled.Payment, Section.PAYABLES),
        Triple("Gastos", Icons.Filled.ReceiptLong, Section.EXPENSES),
        Triple("Flujo de efectivo", Icons.Filled.AccountBalanceWallet, Section.CASH_FLOW),
        Triple("Centro de Control", Icons.Filled.Settings, Section.BUSINESS_PROFILE)
    ) + listOf(
        Triple("Producción propia", Icons.Filled.Build, Section.PRODUCTION),
        Triple("Ayuda y soporte", Icons.Filled.HelpOutline, Section.HELP)
    )
    Column(
        Modifier.width(sidebarWidth).fillMaxHeight()
            .background(
                androidx.compose.ui.graphics.Brush.linearGradient(
                    listOf(Color(0xFF061A35), Color(0xFF071127), Color(0xFF160F32), Color(0xFF04152B))
                )
            )
            .padding(horizontal = 9.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(7.dp)
    ) {
        Column(Modifier.fillMaxWidth().padding(vertical = 12.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            PrimordiaSynBrandMark(54.dp)
            Text("PrimordiaSyn", color = Color.White, fontSize = 18.sp, fontWeight = FontWeight.Black)
            Text("GESTIÓN INTELIGENTE", color = Color(0xFFC2D5EE), fontSize = 9.sp, letterSpacing = 1.4.sp)
        }
        HorizontalDivider(color = Blue.copy(alpha = 0.34f))
        Column(
            Modifier.weight(1f).fillMaxWidth().verticalScroll(androidx.compose.foundation.rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(5.dp)
        ) {
            entries.filter { (showProduction || it.third != Section.PRODUCTION) && (showServices || it.third != Section.SERVICES) && (showAgenda || it.third != Section.AGENDA) }.forEach { (label, icon, destination) ->
                val active = selected == destination
                Surface(
                    onClick = { onSelect(destination) },
                    modifier = Modifier.fillMaxWidth().heightIn(min = 45.dp),
                    shape = RoundedCornerShape(13.dp),
                    color = if (active) Color(0xFF164A70) else Color(0xFF0A1A35),
                    border = androidx.compose.foundation.BorderStroke(
                        if (active) 1.5.dp else 1.dp,
                        if (active) sectionAccentColor(destination).copy(alpha = 1f)
                        else Color(0xFF4776A8).copy(alpha = 0.58f)
                    ),
                    shadowElevation = if (active) 13.dp else 3.dp
                ) {
                    Row(
                        Modifier.fillMaxWidth().background(
                            androidx.compose.ui.graphics.Brush.horizontalGradient(
                                listOf(
                                    if (active) sectionAccentColor(destination).copy(alpha = 0.30f) else Color(0xFF0D2442),
                                    if (active) Color(0xFF12395D) else Color(0xFF111B38),
                                    Color(0xFF0A142C)
                                )
                            )
                        ).padding(horizontal = 9.dp, vertical = 9.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(9.dp)
                    ) {
                        Box(
                            Modifier.size(33.dp).background(
                                androidx.compose.ui.graphics.Brush.linearGradient(
                                    listOf(
                                        sectionAccentColor(destination).copy(alpha = if (active) 0.34f else 0.20f),
                                        Color(0xFF0A1B36)
                                    )
                                ),
                                RoundedCornerShape(10.dp)
                            ),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(icon, contentDescription = null, tint = sectionAccentColor(destination), modifier = Modifier.size(21.dp))
                        }
                        Text(
                            label,
                            modifier = Modifier.weight(1f),
                            color = if (active) Color.White else Color(0xFFD7E5F6),
                            fontSize = 13.sp,
                            lineHeight = 16.sp,
                            maxLines = 2,
                            softWrap = true,
                            overflow = TextOverflow.Ellipsis,
                            fontWeight = if (active) FontWeight.Bold else FontWeight.Medium
                        )
                        if (active) {
                            Box(Modifier.size(6.dp).background(sectionAccentColor(destination), androidx.compose.foundation.shape.CircleShape))
                        }
                    }
                }
            }
        }
        HorizontalDivider(color = Blue.copy(alpha = 0.25f))
        Column(Modifier.fillMaxWidth().padding(vertical = 8.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            Text("PrimordiaSyn", color = Color.White, fontSize = 11.sp, fontWeight = FontWeight.Bold)
            Text("Tu negocio, en tus manos", color = Blue, fontSize = 9.sp)
        }
    }
}

@Composable
private fun HelpCenterScreen(productionEnabled: Boolean) {
    val context = LocalContext.current
    val technicalVersion = remember {
        runCatching {
            context.packageManager.getPackageInfo(context.packageName, 0).versionName
                ?: "No disponible"
        }.getOrDefault("No disponible")
    }
    val topics = buildList {
        add("Cómo comenzar" to "Configura primero los datos de tu negocio. Después registra tus productos y existencias, agrega clientes y proveedores, y comienza a registrar las operaciones. Revisa el Inicio para consultar el resumen.")
        add("Centro de Control" to "Abre Centro de Control desde el menú lateral. Allí puedes activar Servicios, Agenda y Producción propia, aplicar los perfiles Comercio, Servicios, Producción o Negocio mixto, y elegir cómo comienzan las ventas y compras nuevas. Los módulos esenciales permanecen disponibles y cambiar la visibilidad no elimina historiales.")
        add("Servicios y Agenda" to "Activa Servicios para administrar tu catálogo. Activa Agenda para gestionar citas y compromisos. Puedes usar Agenda de forma independiente, vinculada a servicios o en ambas modalidades; para las modalidades vinculadas debes mantener Servicios activado. Las citas pendientes o confirmadas permiten corregir título, fecha, duración, precio y notas; las realizadas o canceladas conservan su historial. Las anotaciones con fecha futura programan una notificación del teléfono: debes conceder el permiso de notificaciones de Android. Para cobrar un servicio, marca la cita como realizada y vincúlala desde Ventas. Desactivar estos módulos oculta sus accesos, pero conserva los registros.")
        add("Centro de Acción" to "En Inicio consulta alertas calculadas a partir de los datos registrados: productos agotados o bajo reposición, cuentas por cobrar y por pagar vencidas o que vencen hoy. Selecciona una alerta para abrir el módulo donde puedes revisarla.")
        add("Moneda del negocio" to "En Datos del negocio puedes elegir pesos dominicanos (DOP) o dólares estadounidenses (USD) antes de registrar operaciones. Cuando ya existen operaciones financieras, el cambio se bloquea para proteger los importes históricos.")
        if (BuildConfig.DEBUG) {
            add("Cuenta y licencia" to "En el entorno sandbox puedes iniciar sesión con Google y activar una licencia de demostración mediante Firebase. Esta función no sustituye las compras de Google Play.")
        } else {
            add("Cuenta y licencia" to "La compra y gestión de suscripciones mediante Google Play todavía no está habilitada en esta versión.")
        }
        add("Ventas" to "En Ventas registra cada operación y selecciona los productos y cantidades. Revisa cuidadosamente el tipo de venta y la forma de pago antes de guardar. Las ventas a crédito generan un saldo pendiente; las operaciones mixtas combinan formas de pago.")
        add("Compras" to "Registra las compras a proveedores con sus productos, cantidades y costos. Las compras actualizan las existencias y el costo registrado. Comprueba los datos antes de confirmar.")
        add("Inventario y productos" to "Desde Inventario consulta y administra los productos y sus existencias. Mantén actualizados los costos y revisa las alertas de stock bajo o agotado. Las entradas y salidas también pueden consultarse en los reportes disponibles.")
        add("Clientes y proveedores" to "Registra y mantén actualizados los datos de contacto. Consulta los estados de cuenta para revisar las operaciones y los saldos asociados.")
        add("Por cobrar y por pagar" to "Por cobrar permite revisar las ventas pendientes y registrar abonos de clientes. Por pagar permite consultar las obligaciones con proveedores y registrar sus pagos. Verifica el saldo después de cada movimiento.")
        add("Flujo de efectivo" to "Consulta los movimientos que afectan el efectivo y las cuentas bancarias. Distingue ventas, cobros, pagos y gastos; una venta a crédito no equivale a dinero recibido.")
        add("Gastos" to "Registra los gastos del negocio con su concepto, importe y datos solicitados. Revisa el historial para comprobar que cada gasto quedó registrado correctamente.")
        add("Reportes" to "Selecciona el período disponible y revisa los resultados, movimientos de inventario y auxiliares de cuentas por cobrar o pagar que ofrece la aplicación. Los reportes dependen de las operaciones registradas.")
        add("Devoluciones" to "Utiliza las opciones de devoluciones de ventas o a proveedores para registrar la operación correspondiente. Revisa la referencia y los artículos antes de confirmar.")
        if (productionEnabled) {
            add("Producción propia" to "Este módulo está habilitado en la configuración del negocio. Registra la producción según el flujo disponible y revisa los insumos, cantidades y producto resultante antes de guardar.")
        }
        add("Respaldos y restauración" to "Crea respaldos periódicos y conserva una copia fuera del dispositivo. Protege la contraseña del respaldo. Antes de restaurar, confirma que seleccionaste el archivo correcto; una restauración reemplaza los datos actuales por el contenido del respaldo.")
        add("Seguridad y datos" to "La información de gestión se almacena localmente en el dispositivo y la aplicación protege el acceso mediante la seguridad configurada. Mantén activo el bloqueo del dispositivo y conserva respaldos seguros.")
    }

    Column(
        modifier = Modifier.fillMaxWidth().padding(bottom = 20.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Card(
            colors = CardDefaults.cardColors(containerColor = Panel),
            shape = RoundedCornerShape(20.dp),
            border = androidx.compose.foundation.BorderStroke(1.dp, Color(0xFF08DFFF).copy(alpha = 0.72f)),
            elevation = CardDefaults.cardElevation(defaultElevation = 9.dp)
        ) {
            Column(
                Modifier.fillMaxWidth()
                    .background(androidx.compose.ui.graphics.Brush.linearGradient(listOf(Color(0xFF0D5268), Panel, Navy)))
                    .padding(18.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    Icon(Icons.Filled.HelpOutline, contentDescription = null, tint = Color(0xFF08DFFF), modifier = Modifier.size(30.dp))
                    Text("Centro de ayuda", modifier = Modifier.weight(1f), color = Color.White, fontSize = 22.sp, fontWeight = FontWeight.ExtraBold, maxLines = 2, lineHeight = 25.sp, overflow = TextOverflow.Ellipsis)
                }
                Text("Guía de uso de PrimordiaSyn", color = Color(0xFF08DFFF), fontWeight = FontWeight.Bold, fontSize = 13.sp)
                Text("Consulta las instrucciones de cada módulo. Los pasos descritos corresponden a las funciones disponibles en esta versión.", color = Color(0xFFC2D5EE), fontSize = 12.sp, lineHeight = 18.sp)
            }
        }
        topics.forEachIndexed { index, topic ->
            Card(
                colors = CardDefaults.cardColors(containerColor = Panel),
                shape = RoundedCornerShape(16.dp),
                border = androidx.compose.foundation.BorderStroke(1.dp, Color(0xFF9B70FF).copy(alpha = 0.55f)),
                elevation = CardDefaults.cardElevation(defaultElevation = 6.dp)
            ) {
                Column(Modifier.fillMaxWidth().background(
                    androidx.compose.ui.graphics.Brush.linearGradient(listOf(Color(0xFF102B4C), Color(0xFF17183D), Color(0xFF0A1730)))
                ).padding(15.dp), verticalArrangement = Arrangement.spacedBy(7.dp)) {
                    Text("${index + 1}. ${topic.first}", color = Color.White, fontWeight = FontWeight.Bold, fontSize = 14.sp)
                    Text(topic.second, color = Color(0xFFC2D5EE), fontSize = 13.sp, lineHeight = 19.sp)
                }
            }
        }
        Card(
            colors = CardDefaults.cardColors(containerColor = Panel),
            shape = RoundedCornerShape(18.dp),
            border = androidx.compose.foundation.BorderStroke(1.dp, Color(0xFF9B70FF).copy(alpha = 0.68f)),
            elevation = CardDefaults.cardElevation(defaultElevation = 8.dp)
        ) {
            Column(Modifier.fillMaxWidth().background(
                androidx.compose.ui.graphics.Brush.linearGradient(listOf(Color(0xFF102B4C), Color(0xFF17183D), Color(0xFF0A1730)))
            ).padding(16.dp), verticalArrangement = Arrangement.spacedBy(7.dp)) {
                Text("Acerca de PrimordiaSyn", color = Color.White, fontWeight = FontWeight.ExtraBold, fontSize = 16.sp)
                Text("Identificación: JIDR-v01", color = Color(0xFFB98CFF), fontWeight = FontWeight.Bold, fontSize = 14.sp)
                Text("Versión técnica de la aplicación: $technicalVersion", color = Muted, fontSize = 12.sp)
                Text("JIDR es una identificación abreviada y se mantiene separada de la versión técnica utilizada por Android y Google Play.", color = Muted, fontSize = 13.sp, lineHeight = 19.sp)
            }
        }
        Text("Novedades y mejoras se comunicarán junto con las próximas versiones de PrimordiaSyn.", color = Muted, fontSize = 13.sp, lineHeight = 19.sp)
    }
}

@Composable
private fun PrimordiaSynWelcomeIntro(ownerName: String, businessName: String, onContinue: () -> Unit) {
    Box(
        modifier = Modifier.fillMaxSize().background(
            androidx.compose.ui.graphics.Brush.linearGradient(
                listOf(Color(0xFF08283D), Color(0xFF0D5268), Color(0xFF164A63))
            )
        ).padding(28.dp),
        contentAlignment = Alignment.Center
    ) {
        Column(
            modifier = Modifier.fillMaxWidth(),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            PrimordiaSynBrandMark(116.dp)
            BoxWithConstraints(modifier = Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
                val brandFontSize = (maxWidth.value / 9f).coerceIn(27f, 40f).sp
                Text(
                    "PrimordiaSyn",
                    color = Color.White,
                    fontSize = brandFontSize,
                    fontWeight = FontWeight.Black,
                    letterSpacing = 2.5.sp,
                    maxLines = 1
                )
            }
            Box(Modifier.width(86.dp).height(3.dp).background(Color(0xFF08DFFF), RoundedCornerShape(3.dp)))
            Text(
                "Inteligencia para administrar.\nControl para crecer.",
                color = Color(0xFFE4F3F0),
                fontSize = 17.sp,
                lineHeight = 25.sp,
                fontWeight = FontWeight.Medium,
                textAlign = androidx.compose.ui.text.style.TextAlign.Center
            )
            if (businessName.isNotBlank()) {
                Text(
                    businessName.trim(),
                    color = Color.White,
                    fontSize = 19.sp,
                    fontWeight = FontWeight.Bold,
                    textAlign = androidx.compose.ui.text.style.TextAlign.Center
                )
            }
            if (ownerName.isNotBlank()) {
                Spacer(Modifier.height(4.dp))
                Text("PROPIETARIO", color = Muted, fontSize = 10.sp, letterSpacing = 2.sp, fontWeight = FontWeight.Bold)
                Text(ownerName.trim(), color = Color(0xFF9B70FF), fontSize = 20.sp, fontWeight = FontWeight.SemiBold, textAlign = androidx.compose.ui.text.style.TextAlign.Center, maxLines = 2, overflow = TextOverflow.Ellipsis)
            }
            Spacer(Modifier.height(10.dp))
            Button(
                onClick = onContinue,
                shape = RoundedCornerShape(16.dp),
                colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF08DFFF), contentColor = Navy),
                contentPadding = PaddingValues(horizontal = 30.dp, vertical = 14.dp)
            ) {
                Text("Entrar a PrimordiaSyn", fontSize = 15.sp, fontWeight = FontWeight.ExtraBold, maxLines = 2, softWrap = true, textAlign = androidx.compose.ui.text.style.TextAlign.Center)
            }
        }
    }
}

@Composable
private fun Header(ownerName: String, businessName: String) {
    val today = LocalDate.now().format(java.time.format.DateTimeFormatter.ofPattern("dd MMM yyyy", Locale("es", "DO")))
    val welcomeName = ownerName.trim().ifBlank { businessName.trim().ifBlank { "tu negocio" } }
    val compactHeader = LocalConfiguration.current.screenWidthDp < 420
    Card(
        modifier = Modifier.fillMaxWidth().padding(top = 10.dp, bottom = 4.dp),
        shape = RoundedCornerShape(25.dp),
        colors = CardDefaults.cardColors(containerColor = Navy),
        border = androidx.compose.foundation.BorderStroke(1.dp, Blue.copy(alpha = 0.65f)),
        elevation = CardDefaults.cardElevation(defaultElevation = 8.dp)
    ) {
        Column(
            Modifier.fillMaxWidth().background(
                androidx.compose.ui.graphics.Brush.linearGradient(
                    listOf(Color(0xFF06112D), Color(0xFF092B59), Color(0xFF170D45))
                )
            ).padding(horizontal = if (compactHeader) 13.dp else 18.dp, vertical = if (compactHeader) 12.dp else 15.dp),
            verticalArrangement = Arrangement.spacedBy(if (compactHeader) 9.dp else 12.dp)
        ) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(if (compactHeader) 9.dp else 12.dp)) {
                PrimordiaSynBrandMark(if (compactHeader) 46.dp else 58.dp)
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text("PrimordiaSyn", color = Color.White, fontSize = if (compactHeader) 20.sp else 25.sp, fontWeight = FontWeight.Black, letterSpacing = 0.3.sp, maxLines = 1, softWrap = false)
                    Text("GESTIÓN INTELIGENTE  •  SIN LÍMITES", color = Blue, fontSize = if (compactHeader) 8.sp else 10.sp, fontWeight = FontWeight.Bold, letterSpacing = if (compactHeader) 0.7.sp else 1.5.sp, maxLines = 1, softWrap = false, overflow = TextOverflow.Ellipsis)
                }
                Box(Modifier.size(if (compactHeader) 8.dp else 10.dp).background(Green, RoundedCornerShape(50)))
            }
            HorizontalDivider(color = Blue.copy(alpha = 0.32f))
            if (compactHeader) {
                Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(7.dp)) {
                    Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
                        Text("Bienvenido", color = Color(0xFFC2D5EE), fontSize = 12.sp)
                        Text(welcomeName, color = Color.White, fontSize = 16.sp, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        if (businessName.isNotBlank() && !businessName.trim().equals(welcomeName.trim(), ignoreCase = true)) Text(businessName.trim(), color = Blue, fontSize = 11.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                        Text(today, color = Color.White, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                        Text("INFORMACIÓN LOCAL", color = Blue.copy(alpha = 0.88f), fontSize = 9.sp, letterSpacing = 0.7.sp)
                    }
                }
            } else {
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                        Text("Bienvenido", color = Color(0xFFC2D5EE), fontSize = 12.sp)
                        Text(welcomeName, color = Color.White, fontSize = 18.sp, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        if (businessName.isNotBlank() && !businessName.trim().equals(welcomeName.trim(), ignoreCase = true)) Text(businessName.trim(), color = Blue, fontSize = 11.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                    Column(horizontalAlignment = Alignment.End, verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Text(today, color = Color.White, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                        Text("INFORMACIÓN LOCAL", color = Blue.copy(alpha = 0.88f), fontSize = 9.sp, letterSpacing = 1.sp)
                    }
                }
            }
        }
    }
}
@Composable
private fun Metric(
    title: String,
    value: String,
    modifier: Modifier,
    accent: Color,
    compact: Boolean = false
) {
    val symbol = when {
        title.contains("agotado", ignoreCase = true) || title.contains("bajo", ignoreCase = true) -> Icons.Filled.Warning
        title.contains("venta", ignoreCase = true) -> Icons.Filled.ShoppingCart
        title.contains("compra", ignoreCase = true) -> Icons.Filled.ShoppingBag
        title.contains("ganancia", ignoreCase = true) -> Icons.Filled.TrendingUp
        title.contains("cobrar", ignoreCase = true) || title.contains("cobro", ignoreCase = true) -> Icons.Filled.AttachMoney
        title.contains("pagar", ignoreCase = true) || title.contains("pago", ignoreCase = true) -> Icons.Filled.Payment
        title.contains("producto", ignoreCase = true) || title.contains("existencia", ignoreCase = true) || title.contains("activo", ignoreCase = true) -> Icons.Filled.Inventory
        title.contains("gasto", ignoreCase = true) -> Icons.Filled.ReceiptLong
        else -> Icons.Filled.Assessment
    }
    Card(
        modifier,
        shape = RoundedCornerShape(if (compact) 17.dp else 22.dp),
        colors = CardDefaults.cardColors(containerColor = Panel),
        border = androidx.compose.foundation.BorderStroke(1.dp, accent.copy(alpha = 0.82f)),
        elevation = CardDefaults.cardElevation(defaultElevation = 8.dp, pressedElevation = 10.dp)
    ) {
        Column(
            Modifier.fillMaxWidth().background(
                androidx.compose.ui.graphics.Brush.linearGradient(
                    listOf(accent.copy(alpha = 0.36f), Color(0xFF12375A), Color(0xFF171B43), Color(0xFF30204F))
                )
            ).padding(if (compact) 10.dp else 15.dp),
            verticalArrangement = Arrangement.spacedBy(if (compact) 5.dp else 8.dp),
            horizontalAlignment = if (compact) Alignment.CenterHorizontally else Alignment.Start
        ) {
            Row(
                Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Box(
                    Modifier.size(if (compact) 29.dp else 36.dp).background(accent.copy(alpha = 0.18f), RoundedCornerShape(11.dp)),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(symbol, contentDescription = null, tint = accent, modifier = Modifier.size(if (compact) 18.dp else 22.dp))
                }
                Text(
                    title,
                    modifier = Modifier.weight(1f),
                    color = Color.White,
                    fontSize = if (compact) 10.sp else 12.sp,
                    lineHeight = if (compact) 12.sp else 15.sp,
                    fontWeight = FontWeight.Bold,
                    maxLines = 2,
                    overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis
                )
            }
            Text(
                value,
                modifier = if (compact) Modifier.fillMaxWidth() else Modifier,
                color = accent,
                fontWeight = FontWeight.ExtraBold,
                fontSize = if (compact) 17.sp else 20.sp,
                maxLines = 1,
                textAlign = if (compact) androidx.compose.ui.text.style.TextAlign.Center else androidx.compose.ui.text.style.TextAlign.Start,
                overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis
            )
            if (!compact) Text("Dato actualizado desde tus registros", color = Color(0xFFC2D5EE), fontSize = 12.sp)
        }
    }
}

@Composable
private fun PrimordiaSynBrandMark(size: Dp) {
    Box(
        modifier = Modifier.size(size)
            .background(
                androidx.compose.ui.graphics.Brush.linearGradient(
                    listOf(Color(0xFF06283D), Color(0xFF123F72), Color(0xFF102044))
                ),
                RoundedCornerShape(size * 0.28f)
            )
            .border(
                androidx.compose.foundation.BorderStroke(1.dp, Color(0xFF31DCCB).copy(alpha = 0.72f)),
                RoundedCornerShape(size * 0.28f)
            ),
        contentAlignment = Alignment.Center
    ) {
        Canvas(Modifier.fillMaxSize().padding(size * 0.12f)) {
            val w = this.size.width
            val h = this.size.height
            val shield = androidx.compose.ui.graphics.Path().apply {
                moveTo(w * .22f, h * .08f)
                lineTo(w * .78f, h * .08f)
                lineTo(w * .92f, h * .23f)
                lineTo(w * .84f, h * .72f)
                lineTo(w * .50f, h * .94f)
                lineTo(w * .16f, h * .72f)
                lineTo(w * .08f, h * .23f)
                close()
            }
            drawPath(shield, Color(0xFF31DCCB).copy(alpha = .10f))
            drawPath(
                shield,
                Color(0xFF62E8E2),
                style = androidx.compose.ui.graphics.drawscope.Stroke(
                    width = (size.value * 0.025f).dp.toPx()
                )
            )
            val inner = androidx.compose.ui.graphics.Path().apply {
                moveTo(w * .29f, h * .17f)
                lineTo(w * .71f, h * .17f)
                lineTo(w * .82f, h * .27f)
                lineTo(w * .75f, h * .66f)
                lineTo(w * .50f, h * .82f)
                lineTo(w * .25f, h * .66f)
                lineTo(w * .18f, h * .27f)
                close()
            }
            drawPath(
                inner,
                Color.White.copy(alpha = .16f),
                style = androidx.compose.ui.graphics.drawscope.Stroke(
                    width = (size.value * 0.009f).dp.toPx()
                )
            )
            drawLine(
                Color(0xFFFFC85C),
                androidx.compose.ui.geometry.Offset(w * .34f, h * .78f),
                androidx.compose.ui.geometry.Offset(w * .66f, h * .78f),
                strokeWidth = (size.value * 0.018f).dp.toPx(),
                cap = androidx.compose.ui.graphics.StrokeCap.Round
            )
        }
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.Center
        ) {
            Text(
                "P",
                color = Color(0xFF62E8E2),
                fontSize = (size.value * 0.43f).sp,
                fontWeight = FontWeight.Black,
                letterSpacing = (-2).sp
            )
            Text(
                "S",
                color = Color(0xFFFFC85C),
                fontSize = (size.value * 0.43f).sp,
                fontWeight = FontWeight.Black,
                letterSpacing = (-2).sp
            )
        }
    }
}

@Composable
private fun ReportDateInput(
    value: String,
    onValueChange: (String) -> Unit,
    label: String,
    modifier: Modifier = Modifier
) {
    OutlinedTextField(
        value = value,
        onValueChange = onValueChange,
        label = { Text(label, maxLines = 1, softWrap = false, overflow = TextOverflow.Ellipsis) },
        singleLine = true,
        modifier = modifier,
        shape = RoundedCornerShape(14.dp),
        colors = androidx.compose.material3.TextFieldDefaults.colors(
            focusedTextColor = Color.White,
            unfocusedTextColor = Color.White,
            focusedLabelColor = Color(0xFF08DFFF),
            unfocusedLabelColor = Muted,
            focusedIndicatorColor = Color(0xFF08DFFF),
            unfocusedIndicatorColor = Color(0xFF39758A).copy(alpha = 0.78f),
            cursorColor = Color(0xFF08DFFF),
            focusedContainerColor = Color(0xFF123B50),
            unfocusedContainerColor = Color(0xFF0B2940)
        )
    )
}

@Composable
private fun ReportDateQuickRanges(
    onSelect: (LocalDate, LocalDate) -> Unit
) {
    val today = LocalDate.now()
    val quickRangeShape = RoundedCornerShape(12.dp)
    val quickRangeColor = Color(0xFF0B2440)
    val quickRangeAccent = Color(0xFF35D4F4)
    FlowRow(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Surface(
            onClick = { onSelect(today, today) },
            shape = quickRangeShape,
            color = quickRangeColor,
            contentColor = quickRangeAccent,
            border = androidx.compose.foundation.BorderStroke(1.dp, quickRangeAccent.copy(alpha = 0.48f))
        ) {
            Text("Hoy", modifier = Modifier.padding(horizontal = 14.dp, vertical = 9.dp), maxLines = 1, softWrap = false, fontWeight = FontWeight.SemiBold)
        }
        Surface(
            onClick = { onSelect(today.minusDays(6), today) },
            shape = quickRangeShape,
            color = quickRangeColor,
            contentColor = quickRangeAccent,
            border = androidx.compose.foundation.BorderStroke(1.dp, quickRangeAccent.copy(alpha = 0.48f))
        ) {
            Text("7 días", modifier = Modifier.padding(horizontal = 14.dp, vertical = 9.dp), maxLines = 1, softWrap = false, fontWeight = FontWeight.SemiBold)
        }
        Surface(
            onClick = { onSelect(today.withDayOfMonth(1), today) },
            shape = quickRangeShape,
            color = quickRangeColor,
            contentColor = quickRangeAccent,
            border = androidx.compose.foundation.BorderStroke(1.dp, quickRangeAccent.copy(alpha = 0.48f))
        ) {
            Text("Este mes", modifier = Modifier.padding(horizontal = 14.dp, vertical = 9.dp), maxLines = 1, softWrap = false, fontWeight = FontWeight.SemiBold)
        }
    }
}

@Composable
private fun ReportSectionHeader(title: String) {
    val normalizedTitle = title.lowercase(Locale.ROOT)
    val accent = when {
        "inventario" in normalizedTitle -> Color(0xFF35D4C5)
        "cobrar" in normalizedTitle -> Color(0xFF42D99A)
        "pagar" in normalizedTitle -> Color(0xFFFF8A75)
        "export" in normalizedTitle || "reporte" in normalizedTitle -> Blue
        "compra" in normalizedTitle -> Gold
        "devolución" in normalizedTitle || "devolucion" in normalizedTitle -> Blue
        "producción" in normalizedTitle || "produccion" in normalizedTitle -> Gold
        "gasto" in normalizedTitle -> Gold
        "venta" in normalizedTitle -> Color(0xFF29C7F2)
        else -> Color(0xFF54C7FF)
    }
    val symbol = when {
        "inventario" in normalizedTitle -> Icons.Filled.Inventory
        "cobrar" in normalizedTitle -> Icons.Filled.AttachMoney
        "pagar" in normalizedTitle -> Icons.Filled.Payment
        "compra" in normalizedTitle -> Icons.Filled.ShoppingBag
        "devolución" in normalizedTitle || "devolucion" in normalizedTitle -> Icons.Filled.Refresh
        "producción" in normalizedTitle || "produccion" in normalizedTitle -> Icons.Filled.Build
        "gasto" in normalizedTitle -> Icons.Filled.ReceiptLong
        "venta" in normalizedTitle -> Icons.Filled.ShoppingCart
        else -> Icons.Filled.Assessment
    }
    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(18.dp),
        colors = CardDefaults.cardColors(containerColor = Color(0xFF081A35)),
        border = androidx.compose.foundation.BorderStroke(1.dp, accent.copy(alpha = 0.62f)),
        elevation = CardDefaults.cardElevation(defaultElevation = 5.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth()
                .background(
                    Brush.linearGradient(
                        listOf(
                            accent.copy(alpha = 0.28f),
                            Color(0xFF102B4C),
                            Color(0xFF171A3C),
                            Color(0xFF071329)
                        )
                    )
                )
                .padding(horizontal = 15.dp, vertical = 13.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Box(
                modifier = Modifier.size(42.dp)
                    .background(
                        Brush.linearGradient(
                            listOf(accent.copy(alpha = 0.34f), accent.copy(alpha = 0.10f))
                        ),
                        RoundedCornerShape(13.dp)
                    )
                    .border(1.dp, accent.copy(alpha = 0.52f), RoundedCornerShape(13.dp)),
                contentAlignment = Alignment.Center
            ) {
                Icon(symbol, contentDescription = null, tint = accent, modifier = Modifier.size(23.dp))
            }
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(3.dp)
            ) {
                Text(
                    title,
                    color = Color.White,
                    fontSize = 15.sp,
                    lineHeight = 19.sp,
                    fontWeight = FontWeight.ExtraBold,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    "GESTIÓN · PRIMORDIASYN",
                    color = accent.copy(alpha = 0.92f),
                    fontSize = 9.sp,
                    fontWeight = FontWeight.Bold,
                    letterSpacing = 1.15.sp,
                    maxLines = 1
                )
            }
            Box(
                Modifier.width(3.dp).height(34.dp)
                    .background(
                        Brush.verticalGradient(listOf(accent, accent.copy(alpha = 0.12f))),
                        RoundedCornerShape(3.dp)
                    )
            )
        }
    }
}

@Composable
private fun HistoryPaginationBar(
    pageIndex: Int,
    total: Int,
    onPrevious: () -> Unit,
    onNext: () -> Unit,
    pageSize: Int = HISTORY_PAGE_SIZE
) {
    val pageCount = maxOf(1, (total + pageSize - 1) / pageSize)
    Card(
        modifier = Modifier.fillMaxWidth().border(1.dp, Color(0x8838CFFF), RoundedCornerShape(16.dp)),
        shape = RoundedCornerShape(16.dp),
        colors = CardDefaults.cardColors(containerColor = Panel),
        elevation = CardDefaults.cardElevation(defaultElevation = 5.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth()
                .background(Brush.horizontalGradient(listOf(Color(0xFF102B4C), Color(0xFF172044), Color(0xFF102B3D))))
                .padding(horizontal = 12.dp, vertical = 8.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text("HISTORIAL", color = Color(0xFF65DFFF), fontSize = 10.sp, fontWeight = FontWeight.Bold, letterSpacing = 1.sp)
                Text("Página ${pageIndex + 1} de $pageCount", color = Color.White, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
            }
            Row(horizontalArrangement = Arrangement.spacedBy(4.dp), verticalAlignment = Alignment.CenterVertically) {
                TextButton(
                    onClick = onPrevious,
                    enabled = pageIndex > 0,
                    colors = ButtonDefaults.textButtonColors(contentColor = Blue, disabledContentColor = Muted),
                    contentPadding = PaddingValues(horizontal = 8.dp, vertical = 4.dp)
                ) { Text("Anterior", fontWeight = FontWeight.SemiBold, maxLines = 1, softWrap = false) }
                TextButton(
                    onClick = onNext,
                    enabled = (pageIndex + 1) * pageSize < total,
                    colors = ButtonDefaults.textButtonColors(contentColor = Blue, disabledContentColor = Muted),
                    contentPadding = PaddingValues(horizontal = 8.dp, vertical = 4.dp)
                ) { Text("Siguiente", fontWeight = FontWeight.SemiBold, maxLines = 1, softWrap = false) }
            }
        }
    }
}

@Composable
private fun PanelCard(title: String, detail: String) {
    val normalizedTitle = title.lowercase(Locale.ROOT)
    val accent = when {
        "venta" in normalizedTitle || "cobro" in normalizedTitle -> Color(0xFF29C7F2)
        "compra" in normalizedTitle || "proveedor" in normalizedTitle -> Gold
        "inventario" in normalizedTitle || "producto" in normalizedTitle -> Color(0xFF35D4C5)
        "cliente" in normalizedTitle || "cobrar" in normalizedTitle -> Gold
        "gasto" in normalizedTitle || "pagar" in normalizedTitle -> Gold
        "reporte" in normalizedTitle || "resultado" in normalizedTitle -> Blue
        "efectivo" in normalizedTitle || "flujo" in normalizedTitle || "banco" in normalizedTitle -> Color(0xFF54C7FF)
        "producción" in normalizedTitle || "lote" in normalizedTitle -> Gold
        "devolución" in normalizedTitle || "devolucion" in normalizedTitle -> Blue
        "seguridad" in normalizedTitle || "respaldo" in normalizedTitle || "copia" in normalizedTitle -> Blue
        else -> Blue
    }
    val symbol = when {
        "venta" in normalizedTitle || "cobro" in normalizedTitle -> Icons.Filled.ShoppingCart
        "compra" in normalizedTitle || "proveedor" in normalizedTitle -> Icons.Filled.ShoppingBag
        "inventario" in normalizedTitle || "producto" in normalizedTitle -> Icons.Filled.Inventory
        "cliente" in normalizedTitle -> Icons.Filled.People
        "cobrar" in normalizedTitle -> Icons.Filled.AttachMoney
        "pagar" in normalizedTitle -> Icons.Filled.Payment
        "gasto" in normalizedTitle -> Icons.Filled.ReceiptLong
        "reporte" in normalizedTitle || "resultado" in normalizedTitle -> Icons.Filled.Assessment
        "efectivo" in normalizedTitle || "flujo" in normalizedTitle || "banco" in normalizedTitle -> Icons.Filled.AccountBalanceWallet
        "producción" in normalizedTitle || "lote" in normalizedTitle -> Icons.Filled.Build
        "devolución" in normalizedTitle || "devolucion" in normalizedTitle -> Icons.Filled.Refresh
        "seguridad" in normalizedTitle || "respaldo" in normalizedTitle || "copia" in normalizedTitle -> Icons.Filled.Security
        else -> Icons.Filled.Info
    }
    Box(
        modifier = Modifier.fillMaxWidth(),
        contentAlignment = Alignment.Center
    ) {
        Card(
            modifier = Modifier.fillMaxWidth().widthIn(max = 760.dp),
            shape = RoundedCornerShape(20.dp),
            colors = CardDefaults.cardColors(containerColor = Color(0xFF07172F)),
            border = androidx.compose.foundation.BorderStroke(1.dp, accent.copy(alpha = 0.92f)),
            elevation = CardDefaults.cardElevation(defaultElevation = 9.dp)
        ) {
            Row(
                Modifier.fillMaxWidth().background(
                    androidx.compose.ui.graphics.Brush.linearGradient(
                        listOf(accent.copy(alpha = 0.30f), Color(0xFF12375A), Color(0xFF171B43), Color(0xFF30204F))
                    )
                ),
            ) {
                Box(
                    Modifier.width(4.dp).heightIn(min = 72.dp).fillMaxHeight().background(
                        androidx.compose.ui.graphics.Brush.verticalGradient(
                            listOf(accent, accent.copy(alpha = 0.22f))
                        )
                    )
                )
                Row(
                    Modifier.weight(1f).padding(horizontal = 14.dp, vertical = 14.dp),
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                    verticalAlignment = Alignment.Top
                ) {
                    Box(
                        Modifier.size(38.dp).background(
                            androidx.compose.ui.graphics.Brush.linearGradient(
                                listOf(accent.copy(alpha = 0.28f), accent.copy(alpha = 0.09f))
                            ),
                            RoundedCornerShape(12.dp)
                        ),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(symbol, contentDescription = null, tint = accent, modifier = Modifier.size(22.dp))
                    }
                    Column(
                        Modifier.weight(1f),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Text(title, color = Color.White, fontWeight = FontWeight.ExtraBold, fontSize = 14.sp, lineHeight = 19.sp, maxLines = 2, overflow = TextOverflow.Ellipsis)
                        Text(detail, color = Color(0xFFD0DDF0), fontSize = 13.sp, lineHeight = 19.sp)
                    }
                }
            }
        }
    }
}

private fun validateOpeningBalanceDate(amountCents: Long, dateText: String): String? {
    require(amountCents >= 0L) { "El saldo inicial no puede ser negativo." }
    if (amountCents == 0L) return null
    val date = runCatching { LocalDate.parse(dateText.trim()) }.getOrElse {
        throw IllegalArgumentException("La fecha del saldo inicial debe tener el formato AAAA-MM-DD.")
    }
    require(!date.isAfter(LocalDate.now())) { "La fecha del saldo inicial no puede ser futura." }
    return date.toString()
}

private fun cents(value: String): Long {
    val parsed = BigDecimal(value.trim().replace(",", "."))
    require(parsed >= BigDecimal.ZERO) { "No se aceptan importes negativos." }
    return parsed.setScale(2, RoundingMode.HALF_UP).movePointRight(2).longValueExact()
}

private fun milli(value: String): Long {
    val parsed = BigDecimal(value.trim().replace(",", "."))
    require(parsed >= BigDecimal.ZERO) { "No se acepta existencia negativa." }
    return parsed.setScale(3, RoundingMode.HALF_UP).movePointRight(3).longValueExact()
}

private fun money(value: Long): String = BusinessCurrency.format(value)

private fun quantity(value: Long): String = BigDecimal.valueOf(value, 3).stripTrailingZeros().toPlainString()

@Composable
private fun ProductPhotoThumbnail(productId: String, photoRevision: Int, modifier: Modifier = Modifier) {
    val context = LocalContext.current
    var image by remember(productId, photoRevision) {
        mutableStateOf<androidx.compose.ui.graphics.ImageBitmap?>(null)
    }
    LaunchedEffect(productId, photoRevision) {
        image = withContext(Dispatchers.IO) {
            val file = ProductPhotoSharing.photoFileForThumbnail(context, productId)
            if (file == null) {
                null
            } else {
                val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
                BitmapFactory.decodeFile(file.absolutePath, bounds)
                val sampleSize = if (bounds.outWidth > 0 && bounds.outHeight > 0) {
                    minOf(bounds.outWidth / 240, bounds.outHeight / 240).coerceAtLeast(1)
                } else 1
                val options = BitmapFactory.Options().apply { inSampleSize = sampleSize }
                BitmapFactory.decodeFile(file.absolutePath, options)?.asImageBitmap()
            }
        }
    }
    val thumbnail = image
    Surface(
        modifier = modifier,
        shape = RoundedCornerShape(14.dp),
        color = Panel,
        border = androidx.compose.foundation.BorderStroke(1.dp, Blue.copy(alpha = 0.30f))
    ) {
        if (thumbnail != null) {
            Image(
                bitmap = thumbnail,
                contentDescription = "Fotografía de producto",
                modifier = Modifier.fillMaxSize().clip(RoundedCornerShape(14.dp)),
                contentScale = ContentScale.Crop
            )
        } else {
            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                Icon(Icons.Filled.Inventory, contentDescription = null, tint = Muted, modifier = Modifier.size(28.dp))
            }
        }
    }
}