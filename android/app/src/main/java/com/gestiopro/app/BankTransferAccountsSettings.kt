package com.gestiopro.app

import android.content.Context
import android.content.Intent
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import org.json.JSONArray
import org.json.JSONObject

private data class BankTransferAccount(
    val bank: String,
    val holder: String,
    val number: String,
    val type: String,
    val currency: String
)

private fun shareBankAccountOnWhatsApp(context: Context, account: BankTransferAccount) {
    val message = buildString {
        appendLine("Datos para transferencia bancaria")
        appendLine("Banco: ${account.bank}")
        appendLine("Titular: ${account.holder}")
        appendLine("Número de cuenta: ${account.number}")
        appendLine("Tipo: ${account.type}")
        append("Moneda: ${if (account.currency == "DOP") "RD$ (DOP)" else "US$ (USD)"}")
    }
    val whatsappIntent = Intent(Intent.ACTION_SEND).apply {
        type = "text/plain"
        putExtra(Intent.EXTRA_TEXT, message)
    }
    try {
        whatsappIntent.setPackage("com.whatsapp")
        context.startActivity(whatsappIntent)
    } catch (_: Exception) {
        try {
            whatsappIntent.setPackage("com.whatsapp.w4b")
            context.startActivity(whatsappIntent)
        } catch (_: Exception) {
            whatsappIntent.setPackage(null)
            context.startActivity(Intent.createChooser(whatsappIntent, "Compartir datos de cuenta"))
        }
    }
}

private object BankTransferAccountStore {
    private const val PREFS = "primordiasyn_transfer_accounts"
    private const val KEY = "accounts"

    fun load(context: Context): List<BankTransferAccount> {
        val raw = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getString(KEY, "[]") ?: "[]"
        val array = JSONArray(raw)
        return (0 until array.length()).mapNotNull { index ->
            val item = array.optJSONObject(index) ?: return@mapNotNull null
            val account = BankTransferAccount(
                bank = item.optString("bank").trim(),
                holder = item.optString("holder").trim(),
                number = item.optString("number").trim(),
                type = item.optString("type", "Ahorro"),
                currency = item.optString("currency", "DOP")
            )
            account.takeIf { it.bank.isNotBlank() && it.holder.isNotBlank() && it.number.isNotBlank() &&
                it.type in setOf("Ahorro", "Corriente") && it.currency in setOf("DOP", "USD") }
        }
    }

    fun save(context: Context, accounts: List<BankTransferAccount>) {
        val array = JSONArray()
        accounts.forEach { account ->
            array.put(JSONObject()
                .put("bank", account.bank)
                .put("holder", account.holder)
                .put("number", account.number)
                .put("type", account.type)
                .put("currency", account.currency))
        }
        check(context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putString(KEY, array.toString()).commit()) {
            "No se pudieron guardar las cuentas bancarias."
        }
    }
}

@Composable
fun BankTransferAccountsSettings() {
    val context = LocalContext.current
    val clipboard = LocalClipboardManager.current
    val accounts = remember(context) { mutableStateListOf<BankTransferAccount>().apply { addAll(BankTransferAccountStore.load(context)) } }
    var bank by remember { mutableStateOf("") }
    var holder by remember { mutableStateOf("") }
    var number by remember { mutableStateOf("") }
    var type by remember { mutableStateOf("Ahorro") }
    var currency by remember { mutableStateOf("DOP") }
    var typeMenu by remember { mutableStateOf(false) }
    var currencyMenu by remember { mutableStateOf(false) }
    var editingIndex by remember { mutableStateOf<Int?>(null) }
    var error by remember { mutableStateOf<String?>(null) }
    var expandedAccounts by remember { mutableStateOf(setOf<Int>()) }

    val fieldColors = androidx.compose.material3.OutlinedTextFieldDefaults.colors(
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

    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(19.dp),
        colors = CardDefaults.cardColors(containerColor = Color(0xFF091A32)),
        border = androidx.compose.foundation.BorderStroke(1.dp, Color(0xFF08DFFF).copy(alpha = 0.55f))
    ) {
        Column(Modifier.fillMaxWidth().padding(18.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
            Text("CUENTAS PARA TRANSFERENCIAS", color = Color(0xFF08DFFF), fontWeight = FontWeight.Bold)
            Text(
                "Guarda una o varias cuentas para que tus clientes puedan consultarlas. Los números permanecen ocultos hasta que pulses Mostrar cuenta.",
                color = Color(0xFFB9C9E8),
                style = androidx.compose.material3.MaterialTheme.typography.bodyMedium
            )
            OutlinedTextField(
                value = bank, onValueChange = { bank = it; error = null },
                modifier = Modifier.fillMaxWidth(), singleLine = true, shape = RoundedCornerShape(12.dp),
                colors = fieldColors, label = { Text("Banco") }
            )
            OutlinedTextField(
                value = holder, onValueChange = { holder = it; error = null },
                modifier = Modifier.fillMaxWidth(), singleLine = true, shape = RoundedCornerShape(12.dp),
                colors = fieldColors, label = { Text("Titular de la cuenta") }
            )
            OutlinedTextField(
                value = number, onValueChange = { number = it; error = null },
                modifier = Modifier.fillMaxWidth(), singleLine = true, shape = RoundedCornerShape(12.dp),
                colors = fieldColors, label = { Text("Número de cuenta") }
            )
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    OutlinedButton(onClick = { typeMenu = true }, modifier = Modifier.fillMaxWidth()) { Text("Tipo: $type", maxLines = 1, overflow = TextOverflow.Ellipsis) }
                    DropdownMenu(expanded = typeMenu, onDismissRequest = { typeMenu = false }) {
                        listOf("Ahorro", "Corriente").forEach { option ->
                            DropdownMenuItem(text = { Text(option) }, onClick = { type = option; typeMenu = false })
                        }
                    }
                }
                Column(Modifier.weight(1f)) {
                    OutlinedButton(onClick = { currencyMenu = true }, modifier = Modifier.fillMaxWidth()) { Text(if (currency == "DOP") "Moneda: RD$" else "Moneda: US$", maxLines = 1) }
                    DropdownMenu(expanded = currencyMenu, onDismissRequest = { currencyMenu = false }) {
                        DropdownMenuItem(text = { Text("RD$ · DOP") }, onClick = { currency = "DOP"; currencyMenu = false })
                        DropdownMenuItem(text = { Text("US$ · USD") }, onClick = { currency = "USD"; currencyMenu = false })
                    }
                }
            }
            Button(
                onClick = {
                    val normalizedNumber = number.trim().replace(" ", "")
                    if (bank.isBlank() || holder.isBlank() || normalizedNumber.length !in 4..34) {
                        error = "Completa el banco, el titular y un número de cuenta válido."
                        return@Button
                    }
                    val item = BankTransferAccount(bank.trim(), holder.trim(), normalizedNumber, type, currency)
                    val previous = accounts.toList()
                    val index = editingIndex
                    if (index == null) accounts.add(item) else accounts[index] = item
                    runCatching { BankTransferAccountStore.save(context, accounts.toList()) }
                        .onSuccess {
                            bank = ""; holder = ""; number = ""; type = "Ahorro"; currency = "DOP"; editingIndex = null; error = null
                        }
                        .onFailure {
                            accounts.clear()
                            accounts.addAll(previous)
                            error = it.message ?: "No se pudo guardar la cuenta."
                        }
                },
                modifier = Modifier.fillMaxWidth(),
                colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF087FA8))
            ) {
                Text(if (editingIndex == null) "Guardar cuenta bancaria" else "Guardar cambios", color = Color.White)
            }
            if (editingIndex != null) {
                OutlinedButton(onClick = { bank = ""; holder = ""; number = ""; type = "Ahorro"; currency = "DOP"; editingIndex = null; error = null }, modifier = Modifier.fillMaxWidth()) {
                    Text("Cancelar edición")
                }
            }
            if (error != null) Text(error.orEmpty(), color = Color(0xFFFF8A80), style = androidx.compose.material3.MaterialTheme.typography.bodySmall)

            if (accounts.isNotEmpty()) {
                Text("CUENTAS GUARDADAS · ${accounts.size}", color = Color.White, fontWeight = FontWeight.SemiBold)
                accounts.forEachIndexed { index, account ->
                    Card(
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(14.dp),
                        colors = CardDefaults.cardColors(containerColor = Color(0xFF102744))
                    ) {
                        Column(Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(9.dp)) {
                            Text(account.bank, color = Color.White, fontWeight = FontWeight.Bold, style = androidx.compose.material3.MaterialTheme.typography.titleMedium)
                            Text("${account.holder} · ${account.type} · ${account.currency}", color = Color(0xFFB9C9E8), style = androidx.compose.material3.MaterialTheme.typography.bodyMedium)
                            if (index in expandedAccounts) {
                                Text("Número: ${account.number}", color = Color.White)
                                Button(
                                    onClick = { shareBankAccountOnWhatsApp(context, account) },
                                    modifier = Modifier.fillMaxWidth(),
                                    colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF168A54))
                                ) { Text("Compartir cuenta por WhatsApp", color = Color.White) }
                                OutlinedButton(onClick = { clipboard.setText(AnnotatedString(account.number)) }, modifier = Modifier.fillMaxWidth()) {
                                    Text("Copiar número (opcional)")
                                }
                            }
                            Column(verticalArrangement = Arrangement.spacedBy(9.dp), modifier = Modifier.fillMaxWidth()) {
                                OutlinedButton(
                                    onClick = { expandedAccounts = if (index in expandedAccounts) expandedAccounts - index else expandedAccounts + index },
                                    modifier = Modifier.fillMaxWidth()
                                ) { Text(if (index in expandedAccounts) "Ocultar cuenta" else "Mostrar cuenta", maxLines = 1) }
                                Row(horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.fillMaxWidth()) {
                                    OutlinedButton(
                                        onClick = { bank = account.bank; holder = account.holder; number = account.number; type = account.type; currency = account.currency; editingIndex = index; error = null },
                                        modifier = Modifier.weight(1f)
                                    ) { Text("Editar", maxLines = 1) }
                                    OutlinedButton(
                                        onClick = {
                                            val previous = accounts.toList()
                                            accounts.removeAt(index)
                                            runCatching { BankTransferAccountStore.save(context, accounts.toList()) }
                                                .onFailure { accounts.clear(); accounts.addAll(previous); error = it.message }
                                            expandedAccounts = expandedAccounts - index
                                            if (editingIndex == index) editingIndex = null
                                        },
                                        modifier = Modifier.weight(1f)
                                    ) { Text("Eliminar", maxLines = 1) }
                                }
                            }
                        }
                    }
                }
            } else {
                Text("Todavía no has agregado cuentas bancarias.", color = Color(0xFFB9C9E8), style = androidx.compose.material3.MaterialTheme.typography.bodySmall)
            }
        }
    }
}


@Composable
fun BankTransferAccountsPaymentInfo() {
    val context = LocalContext.current
    val clipboard = LocalClipboardManager.current
    val accounts = remember(context) { BankTransferAccountStore.load(context) }
    var expanded by remember { mutableStateOf(false) }
    if (accounts.isNotEmpty()) {
        Card(
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(15.dp),
            colors = CardDefaults.cardColors(containerColor = Color(0xFF0B203A)),
            border = androidx.compose.foundation.BorderStroke(1.dp, Color(0xFF08DFFF).copy(alpha = 0.45f))
        ) {
            Column(Modifier.fillMaxWidth().padding(13.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("DATOS PARA REALIZAR LA TRANSFERENCIA", color = Color(0xFF08DFFF), fontWeight = FontWeight.Bold)
                Text("Comparte estos datos con el cliente para que pueda completar el pago.", color = Color(0xFFB9C9E8), style = androidx.compose.material3.MaterialTheme.typography.bodySmall)
                OutlinedButton(onClick = { expanded = !expanded }, modifier = Modifier.fillMaxWidth()) {
                    Text(if (expanded) "Ocultar cuentas" else "Mostrar cuentas bancarias")
                }
                if (expanded) {
                    accounts.forEach { account ->
                        Column(
                            Modifier.fillMaxWidth().background(Color(0xFF102744), RoundedCornerShape(12.dp)).padding(11.dp),
                            verticalArrangement = Arrangement.spacedBy(5.dp)
                        ) {
                            Text(account.bank, color = Color.White, fontWeight = FontWeight.Bold)
                            Text("Titular: ${account.holder}", color = Color.White)
                            Text("Tipo: ${account.type} · Moneda: ${account.currency}", color = Color(0xFFB9C9E8), style = androidx.compose.material3.MaterialTheme.typography.bodySmall)
                            Text("Cuenta: ${account.number}", color = Color.White)
                            Button(
                                onClick = { shareBankAccountOnWhatsApp(context, account) },
                                modifier = Modifier.fillMaxWidth(),
                                colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF168A54))
                            ) { Text("Compartir cuenta por WhatsApp", color = Color.White) }
                            OutlinedButton(onClick = { clipboard.setText(AnnotatedString(account.number)) }, modifier = Modifier.fillMaxWidth()) {
                                Text("Copiar número (opcional)")
                            }
                        }
                    }
                }
            }
        }
    }
}
