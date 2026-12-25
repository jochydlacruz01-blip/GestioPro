package com.gestiopro.app

import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.ui.graphics.Brush
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Store
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.Surface
import androidx.compose.material3.TextButton
import androidx.compose.ui.window.Dialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.runtime.*
import java.math.BigDecimal
import java.text.NumberFormat
import java.util.Locale
import java.util.Currency
import java.text.Normalizer
import com.gestiopro.app.domain.Money
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import java.net.URLEncoder
import org.json.JSONObject

data class BusinessProfile(
    val businessName: String = "",
    val ownerName: String = "",
    val showOwnerNameInHeader: Boolean = false,
    val phone: String = "",
    val whatsapp: String = "",
    val address: String = "",
    val email: String = "",
    val taxId: String = "",
    val currencyCode: String = "DOP",
    val productionModuleEnabled: Boolean = false,
    val defaultSaleEntryMode: String = "CATALOG",
    val defaultPurchaseEntryMode: String = "MANUAL"
) {
    fun save(context: Context) {
        require(Money.isCompatibleWithLegacyCentStorage(currencyCode)) { "Selecciona una moneda ISO 4217 válida." }
        require(defaultSaleEntryMode in setOf("CATALOG", "BARCODE")) { "Selecciona una modalidad de venta válida." }
        require(defaultPurchaseEntryMode in setOf("MANUAL", "BARCODE")) { "Selecciona una modalidad de compra válida." }
        context.getSharedPreferences(PREFERENCES, Context.MODE_PRIVATE).edit()
            .putString("businessName", businessName.trim())
            .putString("ownerName", ownerName.trim())
            .putBoolean("showOwnerNameInHeader", showOwnerNameInHeader)
            .putString("phone", phone.trim())
            .putString("whatsapp", whatsapp.trim())
            .putString("address", address.trim())
            .putString("email", email.trim())
            .putString("taxId", taxId.trim())
            .putString("currencyCode", currencyCode)
            .putBoolean("productionModuleEnabled", productionModuleEnabled)
            .putString("defaultSaleEntryMode", defaultSaleEntryMode)
            .putString("defaultPurchaseEntryMode", defaultPurchaseEntryMode)

            .commit()
            .also { check(it) { "No se pudieron guardar los datos del negocio." } }
    }

    companion object {
        private const val PREFERENCES = "nexora_business_profile"

        internal fun exportForBackup(context: Context): String {
            val profile = load(context)
            listOf(profile.businessName, profile.ownerName, profile.phone, profile.whatsapp, profile.address, profile.email, profile.taxId)
                .forEach { require(it.length <= 2_048) { "Un dato del negocio supera el tamaño permitido para el respaldo." } }
            return JSONObject()
                .put("businessName", profile.businessName)
                .put("ownerName", profile.ownerName)
                .put("showOwnerNameInHeader", profile.showOwnerNameInHeader)
                .put("phone", profile.phone)
                .put("whatsapp", profile.whatsapp)
                .put("address", profile.address)
                .put("email", profile.email)
                .put("taxId", profile.taxId)
                .put("currencyCode", profile.currencyCode)
                .put("productionModuleEnabled", profile.productionModuleEnabled)
                .put("defaultSaleEntryMode", profile.defaultSaleEntryMode)
                .put("defaultPurchaseEntryMode", profile.defaultPurchaseEntryMode)
                .toString()
                .also { require(it.length <= 32_768) { "Los datos del negocio superan el tamaño permitido para el respaldo." } }
        }

        private fun parseBackup(serialized: String): BusinessProfile {
            require(serialized.length <= 32_768) { "Los datos del negocio del respaldo son demasiado grandes." }
            val json = JSONObject(serialized)
            val profile = BusinessProfile(
                businessName = json.optString("businessName"),
                ownerName = json.optString("ownerName"),
                showOwnerNameInHeader = json.optBoolean("showOwnerNameInHeader", false),
                phone = json.optString("phone"),
                whatsapp = json.optString("whatsapp"),
                address = json.optString("address"),
                email = json.optString("email"),
                taxId = json.optString("taxId"),
                currencyCode = json.optString("currencyCode", "DOP").takeIf { Money.isCompatibleWithLegacyCentStorage(it) } ?: "DOP",
                productionModuleEnabled = json.optBoolean("productionModuleEnabled", false),
                defaultSaleEntryMode = json.optString("defaultSaleEntryMode", "CATALOG").takeIf { it in setOf("CATALOG", "BARCODE") } ?: "CATALOG",
                defaultPurchaseEntryMode = json.optString("defaultPurchaseEntryMode", "MANUAL").takeIf { it in setOf("MANUAL", "BARCODE") } ?: "MANUAL"
            )
            listOf(profile.businessName, profile.ownerName, profile.phone, profile.whatsapp, profile.address, profile.email, profile.taxId)
                .forEach { require(it.length <= 2_048) { "Un dato del negocio supera el tamaño permitido." } }
            return profile
        }

        /** Validates an optional portable profile without mutating the current business settings. */
        internal fun validateBackup(serialized: String) {
            parseBackup(serialized)
        }

        internal fun restoreFromBackup(context: Context, serialized: String) {
            parseBackup(serialized).save(context)
        }

        fun load(context: Context): BusinessProfile {
            val preferences = context.getSharedPreferences(PREFERENCES, Context.MODE_PRIVATE)
            return BusinessProfile(
                businessName = preferences.getString("businessName", "").orEmpty(),
                ownerName = preferences.getString("ownerName", "").orEmpty(),
                showOwnerNameInHeader = preferences.getBoolean("showOwnerNameInHeader", false),
                phone = preferences.getString("phone", "").orEmpty(),
                whatsapp = preferences.getString("whatsapp", "").orEmpty(),
                address = preferences.getString("address", "").orEmpty(),
                email = preferences.getString("email", "").orEmpty(),
                taxId = preferences.getString("taxId", "").orEmpty(),
                currencyCode = preferences.getString("currencyCode", "DOP").orEmpty().takeIf { Money.isCompatibleWithLegacyCentStorage(it) } ?: "DOP",
                productionModuleEnabled = preferences.getBoolean("productionModuleEnabled", false),
                defaultSaleEntryMode = preferences.getString("defaultSaleEntryMode", "CATALOG").orEmpty().takeIf { it in setOf("CATALOG", "BARCODE") } ?: "CATALOG",
                defaultPurchaseEntryMode = preferences.getString("defaultPurchaseEntryMode", "MANUAL").orEmpty().takeIf { it in setOf("MANUAL", "BARCODE") } ?: "MANUAL"
            )
        }
    }
}

@Composable
fun BusinessProfileEditor(profile: BusinessProfile, currencyChangeAllowed: Boolean = true, onSave: (BusinessProfile) -> Unit) {
    var businessName by remember(profile.businessName, profile.ownerName, profile.phone, profile.whatsapp, profile.address, profile.email, profile.taxId, profile.currencyCode) { mutableStateOf(profile.businessName) }
    var ownerName by remember(profile.businessName, profile.ownerName, profile.phone, profile.whatsapp, profile.address, profile.email, profile.taxId, profile.currencyCode) { mutableStateOf(profile.ownerName) }
    var showOwnerNameInHeader by remember(profile.showOwnerNameInHeader) { mutableStateOf(profile.showOwnerNameInHeader) }
    var phone by remember(profile.businessName, profile.ownerName, profile.phone, profile.whatsapp, profile.address, profile.email, profile.taxId, profile.currencyCode) { mutableStateOf(profile.phone) }
    var whatsapp by remember(profile.businessName, profile.ownerName, profile.phone, profile.whatsapp, profile.address, profile.email, profile.taxId, profile.currencyCode) { mutableStateOf(profile.whatsapp) }
    var address by remember(profile.businessName, profile.ownerName, profile.phone, profile.whatsapp, profile.address, profile.email, profile.taxId, profile.currencyCode) { mutableStateOf(profile.address) }
    var email by remember(profile.businessName, profile.ownerName, profile.phone, profile.whatsapp, profile.address, profile.email, profile.taxId, profile.currencyCode) { mutableStateOf(profile.email) }
    var taxId by remember(profile.businessName, profile.ownerName, profile.phone, profile.whatsapp, profile.address, profile.email, profile.taxId, profile.currencyCode) { mutableStateOf(profile.taxId) }
    var currencyCode by remember(profile.businessName, profile.ownerName, profile.phone, profile.whatsapp, profile.address, profile.email, profile.taxId, profile.currencyCode) { mutableStateOf(profile.currencyCode) }
    var currencyMenuExpanded by remember { mutableStateOf(false) }
    var currencySearchQuery by remember { mutableStateOf("") }
    val currencyLocale = remember { Locale.getDefault() }
    val countryNamesByCurrency = remember(currencyLocale) { currencyCountryNamesByCode(currencyLocale) }
    val availableCurrencies = remember {
        Currency.getAvailableCurrencies()
            .filter { Money.isCompatibleWithLegacyCentStorage(it.currencyCode) }
            .sortedBy { normalizeCurrencySearch(it.getDisplayName(currencyLocale)) }
    }

    var validationError by remember { mutableStateOf<String?>(null) }
    var saveError by remember { mutableStateOf<String?>(null) }
    var saveSuccess by remember { mutableStateOf<String?>(null) }

    // Local visual treatment for this editor only; no shared production-module controls are changed.
    val profileFieldColors = androidx.compose.material3.OutlinedTextFieldDefaults.colors(
        focusedBorderColor = Color(0xFF08DFFF),
        unfocusedBorderColor = Color(0xFF496486),
        focusedLabelColor = Color(0xFF08DFFF),
        unfocusedLabelColor = Color(0xFFB9C9E8),
        cursorColor = Color(0xFF08DFFF),
        focusedTextColor = Color.White,
        unfocusedTextColor = Color.White,
        focusedContainerColor = Color(0xFF0A1730),
        unfocusedContainerColor = Color(0xFF0A1730)
    )

    Box(Modifier.fillMaxWidth(), contentAlignment = androidx.compose.ui.Alignment.TopCenter) {
        Column(Modifier.fillMaxWidth().widthIn(max = 760.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Row(verticalAlignment = androidx.compose.ui.Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(11.dp)) {
            Box(Modifier.background(Color(0xFF9B70FF).copy(alpha = 0.18f), RoundedCornerShape(13.dp)).padding(10.dp)) {
                Icon(Icons.Filled.Store, contentDescription = null, tint = Color(0xFFB98CFF), modifier = Modifier.size(23.dp))
            }
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text("DATOS DEL NEGOCIO", color = Color(0xFF08DFFF), style = MaterialTheme.typography.titleLarge, maxLines = 2, overflow = TextOverflow.Ellipsis)
                Text("Identidad, contacto y preferencias", color = Color(0xFFB9C9E8), style = MaterialTheme.typography.bodySmall, maxLines = 2, overflow = TextOverflow.Ellipsis)
            }
        }
        Text("Completa la información que aparecerá en los recibos y mensajes que compartas con tus clientes.", color = Color(0xFFB9C9E8))
        Text("* Campo obligatorio · (Opcional) No es necesario completarlo.", style = MaterialTheme.typography.bodySmall)
        OutlinedTextField(
            shape = RoundedCornerShape(14.dp),
            colors = profileFieldColors,
            value = businessName,
            onValueChange = { businessName = it; validationError = null; saveError = null; saveSuccess = null },
            label = { Text("Nombre comercial *") },
            modifier = Modifier.fillMaxWidth(),
            singleLine = true,
            isError = validationError != null
        )
        OutlinedTextField(
            ownerName, { ownerName = it; saveError = null; saveSuccess = null }, shape = RoundedCornerShape(14.dp), colors = profileFieldColors, label = { Text("Propietario (opcional)") }, modifier = Modifier.fillMaxWidth(), singleLine = true)
        Row(
            modifier = Modifier.fillMaxWidth().background(Color(0xFF0A1730), RoundedCornerShape(13.dp)).padding(horizontal = 14.dp, vertical = 9.dp),
            verticalAlignment = androidx.compose.ui.Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text("Mostrar propietario en la tarjeta", color = Color.White, style = MaterialTheme.typography.bodyMedium)
                Text("Opcional. El nombre comercial seguirá siendo el principal.", color = Color(0xFFB9C9E8), style = MaterialTheme.typography.bodySmall)
            }
            androidx.compose.material3.Switch(
                checked = showOwnerNameInHeader,
                onCheckedChange = { showOwnerNameInHeader = it }
            )
        }
        OutlinedTextField(
            phone, { phone = it; saveError = null; saveSuccess = null }, shape = RoundedCornerShape(14.dp), colors = profileFieldColors, label = { Text("Teléfono") }, modifier = Modifier.fillMaxWidth(), singleLine = true)
        OutlinedTextField(
            whatsapp, { whatsapp = it; saveError = null; saveSuccess = null }, shape = RoundedCornerShape(14.dp), colors = profileFieldColors, label = { Text("WhatsApp") }, supportingText = { Text("Incluye el código de país.") }, modifier = Modifier.fillMaxWidth(), singleLine = true)
        OutlinedTextField(
            address, { address = it; saveError = null; saveSuccess = null }, shape = RoundedCornerShape(14.dp), colors = profileFieldColors, label = { Text("Dirección") }, modifier = Modifier.fillMaxWidth())
        OutlinedTextField(
            email, { email = it; saveError = null; saveSuccess = null }, shape = RoundedCornerShape(14.dp), colors = profileFieldColors, label = { Text("Correo electrónico") }, modifier = Modifier.fillMaxWidth(), singleLine = true)
        OutlinedTextField(
            taxId, { taxId = it; saveError = null; saveSuccess = null }, shape = RoundedCornerShape(14.dp), colors = profileFieldColors, label = { Text("RNC / identificación fiscal (opcional)") }, modifier = Modifier.fillMaxWidth(), singleLine = true)
        androidx.compose.material3.Card(
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(19.dp),
            colors = androidx.compose.material3.CardDefaults.cardColors(containerColor = Color.Transparent),
            border = BorderStroke(1.dp, Color(0xFF08DFFF).copy(alpha = 0.82f)),
            elevation = androidx.compose.material3.CardDefaults.cardElevation(defaultElevation = 9.dp)
        ) {
            Column(
                Modifier.fillMaxWidth()
                    .background(Brush.linearGradient(listOf(Color(0xFF15506A), Color(0xFF142849), Color(0xFF201B46))))
                    .padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Text("MONEDA DEL NEGOCIO", color = Color(0xFF08DFFF), style = MaterialTheme.typography.titleMedium)
                Text("Se aplicará a precios, ventas, compras, caja, saldos, reportes y recibos.", color = Color(0xFFB9C9E8), style = MaterialTheme.typography.bodySmall)
                Box {
                    androidx.compose.material3.OutlinedButton(
                        onClick = { currencySearchQuery = ""; currencyMenuExpanded = true },
                        enabled = currencyChangeAllowed,
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(13.dp),
                        border = BorderStroke(1.dp, Color(0xFF08DFFF).copy(alpha = 0.65f)),
                        colors = androidx.compose.material3.ButtonDefaults.outlinedButtonColors(
                            contentColor = Color.White,
                            disabledContentColor = Color(0xFFB9C9E8)
                        )
                    ) {
                        Text(currencyLabel(currencyCode), maxLines = 2, softWrap = true, textAlign = androidx.compose.ui.text.style.TextAlign.Center)
                    }
                    if (currencyMenuExpanded) {
                        val filteredCurrencies = availableCurrencies.filter { currency ->
                            currencyMatchesSearch(
                                currency,
                                currencySearchQuery,
                                currencyLocale,
                                countryNamesByCurrency[currency.currencyCode].orEmpty()
                            )
                        }
                        Dialog(onDismissRequest = { currencyMenuExpanded = false }) {
                            Surface(
                                modifier = Modifier.fillMaxWidth(0.94f).widthIn(max = 520.dp).heightIn(max = 560.dp),
                                shape = RoundedCornerShape(22.dp),
                                color = Color(0xFF0A1730),
                                border = BorderStroke(1.dp, Color(0xFF08DFFF).copy(alpha = 0.75f))
                            ) {
                                Column(
                                    modifier = Modifier.fillMaxWidth().padding(18.dp),
                                    verticalArrangement = Arrangement.spacedBy(12.dp)
                                ) {
                                    Text("Seleccionar moneda", color = Color(0xFF08DFFF), style = MaterialTheme.typography.titleLarge)
                                    Text(
                                        "Busca por nombre, código ISO, símbolo o país/región. La lista muestra las monedas compatibles con el registro monetario actual.",
                                        color = Color(0xFFB9C9E8),
                                        style = MaterialTheme.typography.bodySmall
                                    )
                                    OutlinedTextField(
                                        value = currencySearchQuery,
                                        onValueChange = { currencySearchQuery = it },
                                        modifier = Modifier.fillMaxWidth(),
                                        singleLine = true,
                                        shape = RoundedCornerShape(13.dp),
                                        colors = profileFieldColors,
                                        label = { Text("Buscar moneda") },
                                        placeholder = { Text("Ej. dólar, peso, EUR") }
                                    )
                                    if (filteredCurrencies.isEmpty()) {
                                        Text(
                                            "No se encontraron monedas con esa búsqueda.",
                                            color = Color(0xFFB9C9E8),
                                            modifier = Modifier.fillMaxWidth().padding(vertical = 24.dp)
                                        )
                                    } else {
                                        LazyColumn(
                                            modifier = Modifier.fillMaxWidth().weight(1f, fill = false).heightIn(max = 340.dp),
                                            verticalArrangement = Arrangement.spacedBy(3.dp)
                                        ) {
                                            items(filteredCurrencies, key = { it.currencyCode }) { currency ->
                                                TextButton(
                                                    onClick = {
                                                        currencyCode = currency.currencyCode
                                                        currencyMenuExpanded = false
                                                    },
                                                    modifier = Modifier.fillMaxWidth()
                                                ) {
                                                    Row(
                                                        modifier = Modifier.fillMaxWidth().padding(vertical = 5.dp),
                                                        verticalAlignment = androidx.compose.ui.Alignment.CenterVertically,
                                                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                                                    ) {
                                                        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                                            Text(
                                                                currency.getDisplayName(currencyLocale),
                                                                color = Color.White,
                                                                style = MaterialTheme.typography.bodyLarge
                                                            )
                                                            Text(
                                                                "${currency.getSymbol(currencyLocale)}  ·  ${currency.currencyCode}",
                                                                color = Color(0xFFB9C9E8),
                                                                style = MaterialTheme.typography.bodySmall
                                                            )
                                                        }
                                                        if (currency.currencyCode == currencyCode) {
                                                            Text("ACTUAL", color = Color(0xFF08DFFF), style = MaterialTheme.typography.labelSmall)
                                                        }
                                                    }
                                                }
                                            }
                                        }
                                    }
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.End
                                    ) {
                                        TextButton(onClick = { currencyMenuExpanded = false }) {
                                            Text("Cancelar", color = Color(0xFFB9C9E8))
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
                if (!currencyChangeAllowed) {
                    Text("Bloqueada: ya existen operaciones registradas. Esto protege los importes históricos.", color = Color(0xFFFFC46B), style = MaterialTheme.typography.bodySmall)
                }
            }
        }
        if (validationError != null) {
            Text(validationError!!, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall)
        }
        if (saveError != null) {
            Text(saveError!!, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall)
        }
        if (saveSuccess != null) {
            Text(saveSuccess!!, color = Color(0xFF2E9D68), style = MaterialTheme.typography.bodyMedium)
        }
        Button(
            onClick = {
            if (businessName.isBlank()) {
                validationError = "El nombre comercial es obligatorio."
                return@Button
            }
            try {
                onSave(profile.copy(businessName = businessName.trim(), ownerName = ownerName.trim(), showOwnerNameInHeader = showOwnerNameInHeader, phone = phone.trim(), whatsapp = whatsapp.trim(), address = address.trim(), email = email.trim(), taxId = taxId.trim(), currencyCode = currencyCode))
                validationError = null
                saveError = null
                saveSuccess = "✓ Datos del negocio guardados correctamente."
            } catch (error: Exception) {
                saveSuccess = null
                saveError = error.message ?: "No se pudieron guardar los datos. Inténtalo nuevamente."
            }
        }, modifier = Modifier.fillMaxWidth(), shape = RoundedCornerShape(14.dp), colors = androidx.compose.material3.ButtonDefaults.buttonColors(containerColor = Color(0xFF087FA8), contentColor = Color.White)) {
            Text("Guardar datos del negocio", fontWeight = androidx.compose.ui.text.font.FontWeight.SemiBold, maxLines = 2, softWrap = true, textAlign = androidx.compose.ui.text.style.TextAlign.Center)
        }
        }
    }
}

internal fun normalizeWhatsAppPhone(recipientPhone: String): String {
    val rawDigits = recipientPhone.filter { it.isDigit() }
    val digits = if (rawDigits.length == 10) "1$rawDigits" else rawDigits
    require(digits.length in 8..15) { "El teléfono del cliente debe incluir el código de país y tener entre 8 y 15 dígitos." }
    return digits
}

internal fun shouldUseWhatsAppShareSheet(recipientPhone: String): Boolean =
    recipientPhone.isBlank()

fun openWhatsAppMessage(context: Context, recipientPhone: String, message: String) {
    require(message.isNotBlank()) { "El recibo no contiene información para compartir." }
    if (shouldUseWhatsAppShareSheet(recipientPhone)) {
        // Occasional customers have no saved phone: let the user choose WhatsApp
        // and select the recipient manually instead of blocking receipt sharing.
        val shareIntent = Intent(Intent.ACTION_SEND).apply {
            type = "text/plain"
            putExtra(Intent.EXTRA_TEXT, message)
        }
        context.startActivity(Intent.createChooser(shareIntent, "Compartir recibo"))
        return
    }
    val digits = normalizeWhatsAppPhone(recipientPhone)
    val encodedMessage = URLEncoder.encode(message, Charsets.UTF_8.name())
    val uri = Uri.parse("https://wa.me/$digits?text=$encodedMessage")
    context.startActivity(Intent(Intent.ACTION_VIEW, uri))
}

/** Currency formatting shared by the complete application. Ledger amounts remain integer cents. */
object BusinessCurrency {
    var code by mutableStateOf("DOP")

    fun symbol(): String = runCatching {
        Currency.getInstance(code).getSymbol(Locale.getDefault())
    }.getOrDefault(code)

    /** Legacy ledger values remain hundredths until currency-aware persistence is rolled out. */
    fun format(amountCents: Long): String {
        val formatter = NumberFormat.getNumberInstance(Locale.getDefault()).apply {
            minimumFractionDigits = 2
            maximumFractionDigits = 2
        }
        return symbol() + " " + formatter.format(BigDecimal.valueOf(amountCents, 2))
    }
}


internal fun normalizeCurrencySearch(value: String): String =
    Normalizer.normalize(value, Normalizer.Form.NFD)
        .replace(Regex("\\p{Mn}+"), "")
        .lowercase(Locale.ROOT)
        .trim()


internal fun currencyCountryNamesByCode(displayLocale: Locale): Map<String, Set<String>> =
    Locale.getAvailableLocales()
        .asSequence()
        .filter { it.country.isNotBlank() }
        .mapNotNull { countryLocale ->
            runCatching { Currency.getInstance(countryLocale)?.currencyCode to countryLocale.country }
                .getOrNull()
                ?.takeIf { !it.first.isNullOrBlank() }
                ?.let { it.first!! to Locale("", it.second).getDisplayCountry(displayLocale) }
        }
        .filter { it.second.isNotBlank() }
        .groupBy({ it.first }, { it.second })
        .mapValues { (_, names) -> names.toSet() }

internal fun currencyMatchesSearch(
    currency: Currency,
    query: String,
    locale: Locale,
    countryNames: Collection<String> = emptyList()
): Boolean {
    val normalizedQuery = normalizeCurrencySearch(query)
    if (normalizedQuery.isBlank()) return true
    val searchable = normalizeCurrencySearch(
        "${currency.currencyCode} ${currency.getDisplayName(locale)} ${currency.getSymbol(locale)} ${countryNames.joinToString(" ")}"
    )
    return searchable.contains(normalizedQuery)
}

/** Localized ISO 4217 label used by the business-currency selector. */
private fun currencyLabel(currencyCode: String): String {
    val currency = Currency.getInstance(currencyCode)
    val locale = Locale.getDefault()
    val symbol = currency.getSymbol(locale)
    val displayName = currency.getDisplayName(locale)
    return "$symbol · $displayName ($currencyCode)"
}
