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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.graphics.Brush
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Store
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.MaterialTheme
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.runtime.*
import java.math.BigDecimal
import java.text.NumberFormat
import java.util.Locale
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import java.net.URLEncoder
import org.json.JSONObject

data class BusinessProfile(
    val businessName: String = "",
    val ownerName: String = "",
    val phone: String = "",
    val whatsapp: String = "",
    val address: String = "",
    val email: String = "",
    val taxId: String = "",
    val currencyCode: String = "DOP",
    val productionModuleEnabled: Boolean = false
) {
    fun save(context: Context) {
        require(currencyCode in setOf("DOP", "USD")) { "Selecciona una moneda válida." }
        context.getSharedPreferences(PREFERENCES, Context.MODE_PRIVATE).edit()
            .putString("businessName", businessName.trim())
            .putString("ownerName", ownerName.trim())
            .putString("phone", phone.trim())
            .putString("whatsapp", whatsapp.trim())
            .putString("address", address.trim())
            .putString("email", email.trim())
            .putString("taxId", taxId.trim())
            .putString("currencyCode", currencyCode)
            .putBoolean("productionModuleEnabled", productionModuleEnabled)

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
                .put("phone", profile.phone)
                .put("whatsapp", profile.whatsapp)
                .put("address", profile.address)
                .put("email", profile.email)
                .put("taxId", profile.taxId)
                .put("currencyCode", profile.currencyCode)
                .put("productionModuleEnabled", profile.productionModuleEnabled)
                .toString()
                .also { require(it.length <= 32_768) { "Los datos del negocio superan el tamaño permitido para el respaldo." } }
        }

        private fun parseBackup(serialized: String): BusinessProfile {
            require(serialized.length <= 32_768) { "Los datos del negocio del respaldo son demasiado grandes." }
            val json = JSONObject(serialized)
            val profile = BusinessProfile(
                businessName = json.optString("businessName"),
                ownerName = json.optString("ownerName"),
                phone = json.optString("phone"),
                whatsapp = json.optString("whatsapp"),
                address = json.optString("address"),
                email = json.optString("email"),
                taxId = json.optString("taxId"),
                currencyCode = json.optString("currencyCode", "DOP").takeIf { it in setOf("DOP", "USD") } ?: "DOP",
                productionModuleEnabled = json.optBoolean("productionModuleEnabled", false)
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
                phone = preferences.getString("phone", "").orEmpty(),
                whatsapp = preferences.getString("whatsapp", "").orEmpty(),
                address = preferences.getString("address", "").orEmpty(),
                email = preferences.getString("email", "").orEmpty(),
                taxId = preferences.getString("taxId", "").orEmpty(),
                currencyCode = preferences.getString("currencyCode", "DOP").orEmpty().takeIf { it in setOf("DOP", "USD") } ?: "DOP",
                productionModuleEnabled = preferences.getBoolean("productionModuleEnabled", false)
            )
        }
    }
}

@Composable
fun BusinessProfileEditor(profile: BusinessProfile, currencyChangeAllowed: Boolean = true, onSave: (BusinessProfile) -> Unit) {
    var businessName by remember(profile) { mutableStateOf(profile.businessName) }
    var ownerName by remember(profile) { mutableStateOf(profile.ownerName) }
    var phone by remember(profile) { mutableStateOf(profile.phone) }
    var whatsapp by remember(profile) { mutableStateOf(profile.whatsapp) }
    var address by remember(profile) { mutableStateOf(profile.address) }
    var email by remember(profile) { mutableStateOf(profile.email) }
    var taxId by remember(profile) { mutableStateOf(profile.taxId) }
    var productionModuleEnabled by remember(profile) { mutableStateOf(profile.productionModuleEnabled) }
    var currencyCode by remember(profile) { mutableStateOf(profile.currencyCode) }
    var currencyMenuExpanded by remember { mutableStateOf(false) }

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
            ownerName, { ownerName = it; saveError = null; saveSuccess = null }, shape = RoundedCornerShape(14.dp), colors = profileFieldColors, label = { Text("Nombre del propietario (Opcional)") }, modifier = Modifier.fillMaxWidth(), singleLine = true)
        OutlinedTextField(
            phone, { phone = it; saveError = null; saveSuccess = null }, shape = RoundedCornerShape(14.dp), colors = profileFieldColors, label = { Text("Teléfono (Opcional)") }, modifier = Modifier.fillMaxWidth(), singleLine = true)
        OutlinedTextField(
            whatsapp, { whatsapp = it; saveError = null; saveSuccess = null }, shape = RoundedCornerShape(14.dp), colors = profileFieldColors, label = { Text("WhatsApp con código de país (Opcional)") }, modifier = Modifier.fillMaxWidth(), singleLine = true)
        OutlinedTextField(
            address, { address = it; saveError = null; saveSuccess = null }, shape = RoundedCornerShape(14.dp), colors = profileFieldColors, label = { Text("Dirección (Opcional)") }, modifier = Modifier.fillMaxWidth())
        OutlinedTextField(
            email, { email = it; saveError = null; saveSuccess = null }, shape = RoundedCornerShape(14.dp), colors = profileFieldColors, label = { Text("Correo electrónico (Opcional)") }, modifier = Modifier.fillMaxWidth(), singleLine = true)
        OutlinedTextField(
            taxId, { taxId = it; saveError = null; saveSuccess = null }, shape = RoundedCornerShape(14.dp), colors = profileFieldColors, label = { Text("RNC / identificación fiscal (Opcional)") }, modifier = Modifier.fillMaxWidth(), singleLine = true)
        androidx.compose.material3.Card(
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(16.dp),
            colors = androidx.compose.material3.CardDefaults.cardColors(containerColor = Color(0xFF07172F)),
            border = BorderStroke(1.dp, Color(0xFF08DFFF).copy(alpha = 0.72f)),
            elevation = androidx.compose.material3.CardDefaults.cardElevation(defaultElevation = 7.dp)
        ) {
            Column(Modifier.fillMaxWidth().padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("MONEDA DEL NEGOCIO", color = Color(0xFF08DFFF), style = MaterialTheme.typography.titleMedium)
                Text("Se aplicará a precios, ventas, compras, caja, saldos, reportes y recibos.", color = Color(0xFFB9C9E8), style = MaterialTheme.typography.bodySmall)
                Box {
                    androidx.compose.material3.OutlinedButton(
                        onClick = { currencyMenuExpanded = true },
                        enabled = currencyChangeAllowed,
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(13.dp),
                        border = BorderStroke(1.dp, Color(0xFF08DFFF).copy(alpha = 0.65f)),
                        colors = androidx.compose.material3.ButtonDefaults.outlinedButtonColors(
                            contentColor = Color.White,
                            disabledContentColor = Color(0xFFB9C9E8)
                        )
                    ) {
                        Text(if (currencyCode == "USD") "US$ · Dólar estadounidense (USD)" else "RD$ · Peso dominicano (DOP)", maxLines = 2, softWrap = true, textAlign = androidx.compose.ui.text.style.TextAlign.Center)
                    }
                    androidx.compose.material3.DropdownMenu(expanded = currencyMenuExpanded, onDismissRequest = { currencyMenuExpanded = false }) {
                        androidx.compose.material3.DropdownMenuItem(
                            text = { Text("RD$ · Peso dominicano (DOP)", maxLines = 2, softWrap = true) },
                            onClick = { currencyCode = "DOP"; currencyMenuExpanded = false }
                        )
                        androidx.compose.material3.DropdownMenuItem(
                            text = { Text("US$ · Dólar estadounidense (USD)", maxLines = 2, softWrap = true) },
                            onClick = { currencyCode = "USD"; currencyMenuExpanded = false }
                        )
                    }
                }
                if (!currencyChangeAllowed) {
                    Text("Bloqueada: ya existen operaciones registradas. Esto protege los importes históricos.", color = Color(0xFFFFC46B), style = MaterialTheme.typography.bodySmall)
                }
            }
        }
        androidx.compose.material3.Card(
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(19.dp),
            colors = androidx.compose.material3.CardDefaults.cardColors(containerColor = Color(0xFF101A36)),
            border = BorderStroke(1.dp, Color(0xFFB98CFF).copy(alpha = 0.82f)),
            elevation = androidx.compose.material3.CardDefaults.cardElevation(defaultElevation = 8.dp)
        ) {
            Column(
                Modifier.fillMaxWidth()
                    .background(Brush.linearGradient(listOf(Color(0xFF172B50), Color(0xFF101B38), Color(0xFF24183F))))
                    .padding(14.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Text("MÓDULOS OPCIONALES", style = MaterialTheme.typography.titleMedium, color = Color(0xFFB98CFF))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = androidx.compose.ui.Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                        Text("Producción propia", color = Color.White, fontWeight = androidx.compose.ui.text.font.FontWeight.SemiBold)
                        Text("Activa fabricación por lotes, recetas y consumo de ingredientes. Al desactivarla se oculta el módulo; los registros se conservan.", color = Color(0xFFB9C9E8), style = MaterialTheme.typography.bodySmall)
                    }
                    androidx.compose.material3.Switch(checked = productionModuleEnabled, onCheckedChange = {
                        productionModuleEnabled = it
                        saveError = null
                        saveSuccess = null
                    })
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
                onSave(BusinessProfile(businessName = businessName.trim(), ownerName = ownerName.trim(), phone = phone.trim(), whatsapp = whatsapp.trim(), address = address.trim(), email = email.trim(), taxId = taxId.trim(), currencyCode = currencyCode, productionModuleEnabled = productionModuleEnabled))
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
    fun symbol(): String = if (code == "USD") "US$" else "RD$"
    fun format(amountCents: Long): String {
        val formatter = NumberFormat.getNumberInstance(Locale("es", "DO")).apply {
            minimumFractionDigits = 2
            maximumFractionDigits = 2
        }
        return symbol() + " " + formatter.format(BigDecimal.valueOf(amountCents, 2))
    }
}
