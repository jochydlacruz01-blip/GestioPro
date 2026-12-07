package com.gestiopro.app

import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.Button
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.MaterialTheme
import androidx.compose.ui.graphics.Color
import androidx.compose.runtime.*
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
    val productionModuleEnabled: Boolean = false
) {
    fun save(context: Context) {
        context.getSharedPreferences(PREFERENCES, Context.MODE_PRIVATE).edit()
            .putString("businessName", businessName.trim())
            .putString("ownerName", ownerName.trim())
            .putString("phone", phone.trim())
            .putString("whatsapp", whatsapp.trim())
            .putString("address", address.trim())
            .putString("email", email.trim())
            .putString("taxId", taxId.trim())
            .putBoolean("productionModuleEnabled", productionModuleEnabled)\n            .putBoolean("productionModuleEnabled", productionModuleEnabled)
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
                .put("productionModuleEnabled", profile.productionModuleEnabled)
                .toString()
                .also { require(it.length <= 32_768) { "Los datos del negocio superan el tamaño permitido para el respaldo." } }
        }

        internal fun restoreFromBackup(context: Context, serialized: String) {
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
                productionModuleEnabled = json.optBoolean("productionModuleEnabled", false)
            )
            listOf(profile.businessName, profile.ownerName, profile.phone, profile.whatsapp, profile.address, profile.email, profile.taxId)
                .forEach { require(it.length <= 2_048) { "Un dato del negocio supera el tamaño permitido." } }
            profile.save(context)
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
                productionModuleEnabled = preferences.getBoolean("productionModuleEnabled", false)
            )
        }
    }
}

@Composable
fun BusinessProfileEditor(profile: BusinessProfile, onSave: (BusinessProfile) -> Unit) {
    var businessName by remember(profile) { mutableStateOf(profile.businessName) }
    var ownerName by remember(profile) { mutableStateOf(profile.ownerName) }
    var phone by remember(profile) { mutableStateOf(profile.phone) }
    var whatsapp by remember(profile) { mutableStateOf(profile.whatsapp) }
    var address by remember(profile) { mutableStateOf(profile.address) }
    var email by remember(profile) { mutableStateOf(profile.email) }
    var taxId by remember(profile) { mutableStateOf(profile.taxId) }
    var productionModuleEnabled by remember(profile) { mutableStateOf(profile.productionModuleEnabled) }\n    var productionModuleEnabled by remember(profile) { mutableStateOf(profile.productionModuleEnabled) }
    var validationError by remember { mutableStateOf<String?>(null) }
    var saveError by remember { mutableStateOf<String?>(null) }
    var saveSuccess by remember { mutableStateOf<String?>(null) }

    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Text("DATOS DEL NEGOCIO")
        Text("Completa la información que aparecerá en los recibos y mensajes que compartas con tus clientes.")
        Text("* Campo obligatorio · (Opcional) No es necesario completarlo.", style = MaterialTheme.typography.bodySmall)
        OutlinedTextField(
            value = businessName,
            onValueChange = { businessName = it; validationError = null; saveError = null; saveSuccess = null },
            label = { Text("Nombre comercial *") },
            modifier = Modifier.fillMaxWidth(),
            singleLine = true,
            isError = validationError != null
        )
        OutlinedTextField(ownerName, { ownerName = it; saveError = null; saveSuccess = null }, label = { Text("Nombre del propietario (Opcional)") }, modifier = Modifier.fillMaxWidth(), singleLine = true)
        OutlinedTextField(phone, { phone = it; saveError = null; saveSuccess = null }, label = { Text("Teléfono (Opcional)") }, modifier = Modifier.fillMaxWidth(), singleLine = true)
        OutlinedTextField(whatsapp, { whatsapp = it; saveError = null; saveSuccess = null }, label = { Text("WhatsApp con código de país (Opcional)") }, modifier = Modifier.fillMaxWidth(), singleLine = true)
        OutlinedTextField(address, { address = it; saveError = null; saveSuccess = null }, label = { Text("Dirección (Opcional)") }, modifier = Modifier.fillMaxWidth())
        OutlinedTextField(email, { email = it; saveError = null; saveSuccess = null }, label = { Text("Correo electrónico (Opcional)") }, modifier = Modifier.fillMaxWidth(), singleLine = true)
        OutlinedTextField(taxId, { taxId = it; saveError = null; saveSuccess = null }, label = { Text("RNC / identificación fiscal (Opcional)") }, modifier = Modifier.fillMaxWidth(), singleLine = true)
        androidx.compose.material3.Card(modifier = Modifier.fillMaxWidth()) {
            Column(Modifier.fillMaxWidth().padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text("MÓDULOS OPCIONALES", style = MaterialTheme.typography.titleMedium)
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = androidx.compose.ui.Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                        Text("Producción propia", fontWeight = androidx.compose.ui.text.font.FontWeight.SemiBold)
                        Text("Activa fabricación por lotes, recetas y consumo de ingredientes. Al desactivarla se oculta el módulo; los registros se conservan.", style = MaterialTheme.typography.bodySmall)
                    }
                    androidx.compose.material3.Switch(checked = productionModuleEnabled, onCheckedChange = {
                        productionModuleEnabled = it
                        saveError = null
                        saveSuccess = null
                    })
                }
            }
        }
        androidx.compose.material3.Card(modifier = Modifier.fillMaxWidth()) {
            Column(Modifier.fillMaxWidth().padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text("MÓDULOS OPCIONALES", style = MaterialTheme.typography.titleMedium)
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = androidx.compose.ui.Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                        Text("Producción propia", fontWeight = androidx.compose.ui.text.font.FontWeight.SemiBold)
                        Text("Activa fabricación por lotes, recetas y consumo de ingredientes. Al desactivarla se oculta el módulo; los registros se conservan.", style = MaterialTheme.typography.bodySmall)
                    }
                    Switch(checked = productionModuleEnabled, onCheckedChange = {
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
        Button(onClick = {
            if (businessName.isBlank()) {
                validationError = "El nombre comercial es obligatorio."
                return@Button
            }
            try {
                onSave(BusinessProfile(businessName.trim(), ownerName.trim(), phone.trim(), whatsapp.trim(), address.trim(), email.trim(), taxId.trim(), productionModuleEnabled))
                validationError = null
                saveError = null
                saveSuccess = "✓ Datos del negocio guardados correctamente."
            } catch (error: Exception) {
                saveSuccess = null
                saveError = error.message ?: "No se pudieron guardar los datos. Inténtalo nuevamente."
            }
        }, modifier = Modifier.fillMaxWidth()) {
            Text("Guardar datos del negocio")
        }
    }
}

internal fun normalizeWhatsAppPhone(recipientPhone: String): String {
    val rawDigits = recipientPhone.filter { it.isDigit() }
    val digits = if (rawDigits.length == 10) "1$rawDigits" else rawDigits
    require(digits.length in 8..15) { "El teléfono del cliente debe incluir el código de país y tener entre 8 y 15 dígitos." }
    return digits
}

fun openWhatsAppMessage(context: Context, recipientPhone: String, message: String) {
    val digits = normalizeWhatsAppPhone(recipientPhone)
    val encodedMessage = URLEncoder.encode(message, Charsets.UTF_8.name())
    val uri = Uri.parse("https://wa.me/$digits?text=$encodedMessage")
    context.startActivity(Intent(Intent.ACTION_VIEW, uri))
}
