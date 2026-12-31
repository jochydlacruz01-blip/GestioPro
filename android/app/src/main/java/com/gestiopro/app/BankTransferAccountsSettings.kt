package com.gestiopro.app

import android.content.Context
import android.content.Intent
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
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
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
import com.gestiopro.app.data.local.BankAccountCurrency
import com.gestiopro.app.data.local.BankAccountEntity
import com.gestiopro.app.data.local.GestionProDatabase
import java.time.LocalDateTime
import java.util.UUID
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONArray

private fun shareBankAccountOnWhatsApp(context: Context, account: BankAccountEntity) {
    val message = buildString {
        appendLine("Datos para transferencia bancaria")
        appendLine("Banco: ${account.bankName}")
        appendLine("Titular: ${account.accountName}")
        appendLine("Número de cuenta: ${account.accountNumber}")
        appendLine("Tipo: ${account.accountType}")
        append("Moneda: ${BankAccountCurrency.displayName(account.currency)}")
    }
    val intent = Intent(Intent.ACTION_SEND).apply {
        type = "text/plain"
        putExtra(Intent.EXTRA_TEXT, message)
    }
    try {
        intent.setPackage("com.whatsapp")
        context.startActivity(intent)
    } catch (_: Exception) {
        try {
            intent.setPackage("com.whatsapp.w4b")
            context.startActivity(intent)
        } catch (_: Exception) {
            intent.setPackage(null)
            context.startActivity(Intent.createChooser(intent, "Compartir datos de cuenta"))
        }
    }
}

/**
 * The Centro de Control is the single owner of bank-account identity.
 * The legacy SharedPreferences payload is imported once into Room; all operational
 * selectors already read bank_accounts and therefore use this same registry.
 */
@Composable
fun BankTransferAccountsSettings() {
    val context = LocalContext.current
    val clipboard = LocalClipboardManager.current
    val scope = rememberCoroutineScope()
    val dao = remember(context) { GestionProDatabase.getInstance(context).gestionProDao() }
    var accounts by remember { mutableStateOf(emptyList<BankAccountEntity>()) }
    var bank by remember { mutableStateOf("") }
    var holder by remember { mutableStateOf("") }
    var number by remember { mutableStateOf("") }
    var type by remember { mutableStateOf("Ahorro") }
    var currency by remember { mutableStateOf("DOP") }
    var typeMenu by remember { mutableStateOf(false) }
    var currencyMenu by remember { mutableStateOf(false) }
    var editingId by remember { mutableStateOf<String?>(null) }
    var expandedIds by remember { mutableStateOf(emptySet<String>()) }
    var error by remember { mutableStateOf<String?>(null) }
    var busy by remember { mutableStateOf(false) }
    val supportedCurrencies = remember { BankAccountCurrency.supportedCurrencies() }

    suspend fun refreshAndImportLegacy() {
        var current = withContext(Dispatchers.IO) { dao.activeBankAccountsForManagement() }
        val prefs = context.getSharedPreferences("primordiasyn_transfer_accounts", Context.MODE_PRIVATE)
        if (!prefs.getBoolean("room_import_complete", false)) {
            val raw = prefs.getString("accounts", "[]") ?: "[]"
            val legacy = runCatching {
                val array = JSONArray(raw)
                (0 until array.length()).mapNotNull { i ->
                    val item = array.optJSONObject(i) ?: return@mapNotNull null
                    val b = item.optString("bank").trim()
                    val h = item.optString("holder").trim()
                    val n = item.optString("number").trim().replace(" ", "")
                    val t = item.optString("type", "Ahorro")
                    val cur = item.optString("currency", "DOP")
                    if (b.isBlank() || h.isBlank() || n.length !in 4..34 ||
                        t !in setOf("Ahorro", "Corriente") || !BankAccountCurrency.isSupported(cur)) null
                    else BankAccountEntity(
                        id = UUID.nameUUIDFromBytes("$b|$h|$n|$cur".toByteArray()).toString(),
                        bankName = b, accountName = h, accountNumber = n,
                        accountType = t, currency = cur, active = true,
                        createdAt = LocalDateTime.now().toString(),
                        updatedAt = LocalDateTime.now().toString()
                    )
                }
            }.getOrDefault(emptyList())
            withContext(Dispatchers.IO) {
                val workingAccounts = current.toMutableList()
                legacy.forEach { candidate ->
                    val exact = workingAccounts.any {
                        it.bankName.equals(candidate.bankName, true) &&
                            it.accountName.equals(candidate.accountName, true) &&
                            it.accountNumber == candidate.accountNumber &&
                            it.currency == candidate.currency
                    }
                    if (!exact) {
                        // Preserve an existing ledger account and its balance when its
                        // identity matches uniquely; never guess if more than one candidate exists.
                        val legacyMatches = workingAccounts.filter {
                            it.bankName.equals(candidate.bankName, true) &&
                                it.accountName.equals(candidate.accountName, true) &&
                                it.currency == candidate.currency &&
                                it.accountNumber.isBlank()
                        }
                        when (legacyMatches.size) {
                            1 -> {
                                val existing = legacyMatches.single()
                                dao.updateBankAccount(
                                    existing.id, candidate.bankName, candidate.accountName,
                                    candidate.accountNumber, candidate.accountType,
                                    candidate.currency, LocalDateTime.now().toString()
                                )
                                val index = workingAccounts.indexOfFirst { it.id == existing.id }
                                if (index >= 0) workingAccounts[index] = candidate.copy(id = existing.id, createdAt = existing.createdAt)
                            }
                            0 -> {
                                dao.createBankAccount(candidate)
                                workingAccounts.add(candidate)
                            }
                            else -> {
                                // Keep the Control Center account available as its own
                                // canonical record; never attach an ambiguous old balance to it.
                                dao.createBankAccount(candidate)
                                workingAccounts.add(candidate)
                            }
                        }
                    }
                }
            }
            check(prefs.edit().putBoolean("room_import_complete", true).commit()) {
                "No se pudo confirmar la importación de las cuentas anteriores."
            }
            current = withContext(Dispatchers.IO) { dao.activeBankAccountsForManagement() }
        }
        accounts = current
    }

    LaunchedEffect(dao) {
        runCatching { refreshAndImportLegacy() }
            .onFailure { error = it.message ?: "No se pudieron cargar las cuentas bancarias." }
    }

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
            Text("CUENTAS BANCARIAS DEL NEGOCIO", color = Color(0xFF08DFFF), fontWeight = FontWeight.Bold)
            Text(
                "Estas son las mismas cuentas que utilizan Ventas, cobros, pagos, gastos, devoluciones y Flujo de efectivo. Registra cada cuenta una sola vez.",
                color = Color(0xFFB9C9E8),
                style = androidx.compose.material3.MaterialTheme.typography.bodyMedium
            )
            OutlinedTextField(bank, { bank = it; error = null }, modifier = Modifier.fillMaxWidth(),
                singleLine = true, shape = RoundedCornerShape(12.dp), colors = fieldColors, label = { Text("Banco") })
            OutlinedTextField(holder, { holder = it; error = null }, modifier = Modifier.fillMaxWidth(),
                singleLine = true, shape = RoundedCornerShape(12.dp), colors = fieldColors, label = { Text("Titular de la cuenta") })
            OutlinedTextField(number, { number = it; error = null }, modifier = Modifier.fillMaxWidth(),
                singleLine = true, shape = RoundedCornerShape(12.dp), colors = fieldColors, label = { Text("Número de cuenta") })
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    OutlinedButton(onClick = { typeMenu = true }, modifier = Modifier.fillMaxWidth()) {
                        Text("Tipo: $type", maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                    DropdownMenu(typeMenu, { typeMenu = false }) {
                        listOf("Ahorro", "Corriente").forEach {
                            DropdownMenuItem(text = { Text(it) }, onClick = { type = it; typeMenu = false })
                        }
                    }
                }
                Column(Modifier.weight(1f)) {
                    OutlinedButton(onClick = { currencyMenu = true }, modifier = Modifier.fillMaxWidth()) {
                        Text("Moneda: ${BankAccountCurrency.displayName(currency)}", maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                    DropdownMenu(currencyMenu, { currencyMenu = false }) {
                        supportedCurrencies.forEach { option ->
                            DropdownMenuItem(
                                text = { Text(BankAccountCurrency.displayName(option.currencyCode)) },
                                onClick = { currency = option.currencyCode; currencyMenu = false }
                            )
                        }
                    }
                }
            }
            Button(
                enabled = !busy && bank.isNotBlank() && holder.isNotBlank() && number.trim().replace(" ", "").length in 4..34,
                onClick = {
                    busy = true
                    error = null
                    val now = LocalDateTime.now().toString()
                    val normalizedNumber = number.trim().replace(" ", "")
                    scope.launch {
                        try {
                            withContext(Dispatchers.IO) {
                                val id = editingId
                                if (id == null) {
                                    dao.createBankAccount(BankAccountEntity(
                                        id = UUID.randomUUID().toString(),
                                        bankName = bank.trim(), accountName = holder.trim(),
                                        accountNumber = normalizedNumber, accountType = type,
                                        currency = currency, active = true, createdAt = now, updatedAt = now
                                    ))
                                } else {
                                    dao.updateBankAccount(id, bank.trim(), holder.trim(), normalizedNumber, type, currency, now)
                                }
                            }
                            bank = ""; holder = ""; number = ""; type = "Ahorro"; currency = "DOP"; editingId = null
                            refreshAndImportLegacy()
                        } catch (cancelled: kotlinx.coroutines.CancellationException) { throw cancelled }
                        catch (failure: Exception) { error = failure.message ?: "No se pudo guardar la cuenta bancaria." }
                        finally { busy = false }
                    }
                },
                modifier = Modifier.fillMaxWidth(),
                colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF087FA8))
            ) { Text(if (editingId == null) "Guardar cuenta bancaria" else "Guardar cambios", color = Color.White) }
            if (editingId != null) {
                OutlinedButton(onClick = {
                    bank = ""; holder = ""; number = ""; type = "Ahorro"; currency = "DOP"; editingId = null
                }, modifier = Modifier.fillMaxWidth()) { Text("Cancelar edición") }
            }
            if (error != null) Text(error.orEmpty(), color = Color(0xFFFF8A80),
                style = androidx.compose.material3.MaterialTheme.typography.bodySmall)

            if (accounts.isNotEmpty()) {
                Text("CUENTAS REGISTRADAS · ${accounts.size}", color = Color.White, fontWeight = FontWeight.SemiBold)
                accounts.forEach { account ->
                    Card(modifier = Modifier.fillMaxWidth(), shape = RoundedCornerShape(14.dp),
                        colors = CardDefaults.cardColors(containerColor = Color(0xFF102744))) {
                        Column(Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(9.dp)) {
                            Text(account.bankName, color = Color.White, fontWeight = FontWeight.Bold,
                                style = androidx.compose.material3.MaterialTheme.typography.titleMedium)
                            Text("${account.accountName} · ${account.accountType} · ${BankAccountCurrency.displayName(account.currency)}",
                                color = Color(0xFFB9C9E8), style = androidx.compose.material3.MaterialTheme.typography.bodyMedium)
                            if (account.id in expandedIds) {
                                Text("Número: ${account.accountNumber}", color = Color.White)
                                OutlinedButton(onClick = { clipboard.setText(AnnotatedString(account.accountNumber)) },
                                    modifier = Modifier.fillMaxWidth()) { Text("Copiar número") }
                            }
                            OutlinedButton(onClick = {
                                expandedIds = if (account.id in expandedIds) expandedIds - account.id else expandedIds + account.id
                            }, modifier = Modifier.fillMaxWidth()) {
                                Text(if (account.id in expandedIds) "Ocultar cuenta" else "Mostrar cuenta")
                            }
                            Button(onClick = { shareBankAccountOnWhatsApp(context, account) },
                                modifier = Modifier.fillMaxWidth(),
                                colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF168A54))) {
                                Text("Compartir cuenta por WhatsApp", color = Color.White)
                            }
                            OutlinedButton(onClick = {
                                bank = account.bankName; holder = account.accountName; number = account.accountNumber
                                type = account.accountType; currency = account.currency; editingId = account.id; error = null
                            }, modifier = Modifier.fillMaxWidth()) { Text("Editar cuenta") }
                        }
                    }
                }
            } else {
                Text("Todavía no hay cuentas bancarias registradas.", color = Color(0xFFB9C9E8))
            }
        }
    }
}
