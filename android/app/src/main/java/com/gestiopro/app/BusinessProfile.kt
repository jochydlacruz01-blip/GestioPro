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
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import java.net.URLEncoder

data class BusinessProfile(
    val businessName: String = "",
    val ownerName: String = "",
    val phone: String = "",
    val whatsapp: String = "",
    val address: String = "",
    val email: String = "",
    val taxId: String = ""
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
            .apply()
    }

    companion object {
        private const val PREFERENCES = "nexora_business_profile"

        fun load(context: Context): BusinessProfile {
            val preferences = context.getSharedPreferences(PREFERENCES, Context.MODE_PRIVATE)
            return BusinessProfile(
                businessName = preferences.getString("businessName", "").orEmpty(),
                ownerName = preferences.getString("ownerName", "").orEmpty(),
                phone = preferences.getString("phone", "").orEmpty(),
                whatsapp = preferences.getString("whatsapp", "").orEmpty(),
                address = preferences.getString("address", "").orEmpty(),
                email = preferences.getString("email", "").orEmpty(),
                taxId = preferences.getString("taxId", "").orEmpty()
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

    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Text("IDENTIDAD DEL NEGOCIO")
        Text("Estos datos aparecerán en las facturas, recibos y mensajes que compartas con tus clientes.")
        OutlinedTextField(businessName, { businessName = it }, label = { Text("Nombre comercial *") }, modifier = Modifier.fillMaxWidth(), singleLine = true)
        OutlinedTextField(ownerName, { ownerName = it }, label = { Text("Nombre del propietario") }, modifier = Modifier.fillMaxWidth(), singleLine = true)
        OutlinedTextField(phone, { phone = it }, label = { Text("Teléfono del negocio") }, modifier = Modifier.fillMaxWidth(), singleLine = true)
        OutlinedTextField(whatsapp, { whatsapp = it }, label = { Text("WhatsApp del negocio (con código de país)") }, modifier = Modifier.fillMaxWidth(), singleLine = true)
        OutlinedTextField(address, { address = it }, label = { Text("Dirección") }, modifier = Modifier.fillMaxWidth())
        OutlinedTextField(email, { email = it }, label = { Text("Correo electrónico") }, modifier = Modifier.fillMaxWidth(), singleLine = true)
        OutlinedTextField(taxId, { taxId = it }, label = { Text("RNC / identificación fiscal (opcional)") }, modifier = Modifier.fillMaxWidth(), singleLine = true)
        Button(onClick = {
            onSave(BusinessProfile(businessName, ownerName, phone, whatsapp, address, email, taxId))
        }, enabled = businessName.isNotBlank(), modifier = Modifier.fillMaxWidth()) {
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
