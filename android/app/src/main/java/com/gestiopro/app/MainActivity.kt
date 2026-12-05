package com.gestiopro.app

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.gestiopro.app.data.local.*
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.math.BigDecimal
import java.math.RoundingMode
import java.text.NumberFormat
import java.time.LocalDateTime
import java.time.LocalDate
import java.util.Locale
import java.util.UUID

private val Navy = Color(0xFF07152F)
private val Panel = Color(0xFF10264A)
private val Blue = Color(0xFF1677F8)
private val Gold = Color(0xFFFFC629)
private val Muted = Color(0xFFB9C8DF)
private val Green = Color(0xFF28C987)
private val Red = Color(0xFFFF7777)

private enum class Section { HOME, CUSTOMERS, PRODUCTS }

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent { GestionProApp(GestionProDatabase.getInstance(applicationContext)) }
    }
}

@Composable
private fun GestionProApp(database: GestionProDatabase) {
    var section by remember { mutableStateOf(Section.HOME) }
    var refresh by remember { mutableIntStateOf(0) }
    var summary by remember { mutableStateOf<DashboardSummary?>(null) }
    var customers by remember { mutableStateOf(emptyList<CustomerEntity>()) }
    var products by remember { mutableStateOf(emptyList<ProductEntity>()) }
    var message by remember { mutableStateOf<String?>(null) }
    var failure by remember { mutableStateOf<String?>(null) }

    LaunchedEffect(refresh) {
        try {
            val dao = database.gestionProDao()
            val loaded = withContext(Dispatchers.IO) {
                Triple(dao.dashboardSummary(LocalDate.now().toString()), dao.allCustomers(), dao.activeProducts())
            }
            summary = loaded.first
            customers = loaded.second
            products = loaded.third
            failure = null
        } catch (e: Exception) {
            failure = e.message ?: "No se pudieron cargar los datos."
        }
    }

    MaterialTheme(colorScheme = darkColorScheme(primary = Blue, secondary = Gold, background = Navy, surface = Panel, onSurface = Color.White)) {
        Surface(Modifier.fillMaxSize(), color = Navy) {
            LazyColumn(Modifier.fillMaxSize().padding(horizontal = 16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                item { Header() }
                item {
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                        NavItem("Inicio", section == Section.HOME, Modifier.weight(1f)) { section = Section.HOME }
                        NavItem("Clientes", section == Section.CUSTOMERS, Modifier.weight(1f)) { section = Section.CUSTOMERS }
                        NavItem("Productos", section == Section.PRODUCTS, Modifier.weight(1f)) { section = Section.PRODUCTS }
                    }
                }
                if (message != null) item { Text(message!!, color = Green, modifier = Modifier.fillMaxWidth().background(Panel, RoundedCornerShape(10.dp)).padding(12.dp)) }
                if (failure != null) item { Text("Error: " + failure, color = Red) }
                when (section) {
                    Section.HOME -> {
                        item {
                            Column(verticalArrangement = Arrangement.spacedBy(9.dp)) {
                                Row(horizontalArrangement = Arrangement.spacedBy(9.dp)) {
                                    Metric("Ventas hoy", summary?.let { money(it.salesTodayCents) } ?: "—", Modifier.weight(1f), Blue)
                                    Metric("Por cobrar", summary?.let { money(it.receivablesCents) } ?: "—", Modifier.weight(1f), Gold)
                                }
                                Row(horizontalArrangement = Arrangement.spacedBy(9.dp)) {
                                    Metric("Clientes", summary?.customerCount?.toString() ?: "—", Modifier.weight(1f), Green)
                                    Metric("Productos", summary?.activeProductCount?.toString() ?: "—", Modifier.weight(1f), Color(0xFF9C83FF))
                                }
                            }
                        }
                        item { PanelCard("Datos locales", "El panel lee directamente la base Room de este dispositivo. Clientes y productos se guardan y consultan desde sus módulos.") }
                        item { Button(onClick = { refresh++ }, modifier = Modifier.fillMaxWidth()) { Text("Actualizar resumen") } }
                    }
                    Section.CUSTOMERS -> {
                        item {
                            CustomerEditor { name, doc, phone, address ->
                                try {
                                    withContext(Dispatchers.IO) {
                                        database.gestionProDao().insertCustomer(CustomerEntity(
                                            UUID.randomUUID().toString(), name.trim(), doc.trim().ifBlank { null },
                                            phone.trim(), address.trim(), LocalDateTime.now().toString()
                                        ))
                                    }
                                    message = "Cliente guardado."
                                    refresh++
                                } catch (e: Exception) {
                                    message = if (e.message.orEmpty().contains("UNIQUE", true)) "El documento ya existe." else "No se pudo guardar. Verifica los datos."
                                }
                            }
                        }
                        item { Text("Clientes registrados: " + customers.size, color = Color.White, fontWeight = FontWeight.Bold) }
                        if (customers.isEmpty()) item { PanelCard("Sin clientes", "Todavía no hay clientes registrados.") }
                        items(customers, key = { it.id }) { c ->
                            PanelCard(c.name, "Documento: " + (c.document ?: "No indicado") + "\nTeléfono: " + c.phone + "\nDirección: " + c.address)
                        }
                    }
                    Section.PRODUCTS -> {
                        item {
                            ProductEditor { sku, name, cost, price, stock ->
                                try {
                                    withContext(Dispatchers.IO) {
                                        database.gestionProDao().insertProduct(ProductEntity(
                                            UUID.randomUUID().toString(), sku.trim(), name.trim(),
                                            cents(cost), cents(price), milli(stock), true, LocalDateTime.now().toString()
                                        ))
                                    }
                                    message = "Producto guardado."
                                    refresh++
                                } catch (e: Exception) {
                                    message = if (e.message.orEmpty().contains("UNIQUE", true)) "El SKU ya está registrado." else "No se pudo guardar. Revisa importes y existencia."
                                }
                            }
                        }
                        item { Text("Productos activos: " + products.size, color = Color.White, fontWeight = FontWeight.Bold) }
                        if (products.isEmpty()) item { PanelCard("Sin productos", "Todavía no hay productos registrados.") }
                        items(products, key = { it.id }) { p ->
                            PanelCard(p.name, "SKU: " + p.sku + "\nPrecio: " + money(p.priceCents) + " · Costo: " + money(p.costCents) + "\nExistencia: " + quantity(p.stockMilliUnits))
                        }
                    }
                }
                item { Text("GestiónPro Android · almacenamiento local", color = Muted, fontSize = 12.sp, modifier = Modifier.padding(vertical = 22.dp)) }
            }
        }
    }
}

@Composable
private fun NavItem(label: String, selected: Boolean, modifier: Modifier, click: () -> Unit) {
    if (selected) Button(onClick = click, modifier = modifier) { Text(label, fontSize = 11.sp) }
    else TextButton(onClick = click, modifier = modifier) { Text(label, fontSize = 11.sp) }
}

@Composable
private fun CustomerEditor(save: suspend (String, String, String, String) -> Unit) {
    var name by remember { mutableStateOf("") }
    var doc by remember { mutableStateOf("") }
    var phone by remember { mutableStateOf("") }
    var address by remember { mutableStateOf("") }
    var busy by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    EditorCard("Registrar cliente") {
        Field("Nombre completo *", name, { name = it })
        Field("Documento (opcional)", doc, { doc = it })
        Field("Teléfono", phone, { phone = it }, KeyboardType.Phone)
        Field("Dirección", address, { address = it })
        Button(enabled = name.isNotBlank() && !busy, onClick = {
            busy = true
            scope.launch { try { save(name, doc, phone, address) } finally { busy = false } }
        }, modifier = Modifier.fillMaxWidth()) { Text(if (busy) "Guardando…" else "Guardar cliente") }
    }
}

@Composable
private fun ProductEditor(save: suspend (String, String, String, String, String) -> Unit) {
    var sku by remember { mutableStateOf("") }
    var name by remember { mutableStateOf("") }
    var cost by remember { mutableStateOf("0.00") }
    var price by remember { mutableStateOf("0.00") }
    var stock by remember { mutableStateOf("0") }
    var busy by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    EditorCard("Registrar producto") {
        Field("Código SKU *", sku, { sku = it })
        Field("Nombre del producto *", name, { name = it })
        Field("Costo (RD$)", cost, { cost = it }, KeyboardType.Decimal)
        Field("Precio de venta (RD$)", price, { price = it }, KeyboardType.Decimal)
        Field("Existencia", stock, { stock = it }, KeyboardType.Decimal)
        Button(enabled = sku.isNotBlank() && name.isNotBlank() && !busy, onClick = {
            busy = true
            scope.launch { try { save(sku, name, cost, price, stock) } finally { busy = false } }
        }, modifier = Modifier.fillMaxWidth()) { Text(if (busy) "Guardando…" else "Guardar producto") }
    }
}

@Composable
private fun EditorCard(title: String, content: @Composable ColumnScope.() -> Unit) {
    Card(shape = RoundedCornerShape(18.dp), colors = CardDefaults.cardColors(containerColor = Panel)) {
        Column(Modifier.fillMaxWidth().padding(15.dp), verticalArrangement = Arrangement.spacedBy(9.dp), content = {
            Text(title, color = Color.White, fontWeight = FontWeight.Bold, fontSize = 18.sp)
            content()
        })
    }
}

@Composable
private fun Field(label: String, value: String, change: (String) -> Unit, type: KeyboardType = KeyboardType.Text) {
    OutlinedTextField(value, change, modifier = Modifier.fillMaxWidth(), label = { Text(label) },
        singleLine = true, keyboardOptions = KeyboardOptions(keyboardType = type))
}

@Composable
private fun Header() {
    Row(Modifier.fillMaxWidth().padding(top = 24.dp, bottom = 3.dp), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
        Column {
            Text("GestiónPro", color = Color.White, fontSize = 27.sp, fontWeight = FontWeight.ExtraBold)
            Text("Tu negocio en control", color = Muted, fontSize = 13.sp)
        }
        Text("●", color = Green, fontSize = 18.sp, modifier = Modifier.background(Panel, RoundedCornerShape(12.dp)).padding(12.dp))
    }
}

@Composable
private fun Metric(title: String, value: String, modifier: Modifier, accent: Color) {
    Card(modifier, shape = RoundedCornerShape(17.dp), colors = CardDefaults.cardColors(containerColor = Panel)) {
        Column(Modifier.padding(13.dp), verticalArrangement = Arrangement.spacedBy(5.dp)) {
            Text(title, color = Muted, fontSize = 11.sp)
            Text(value, color = Color.White, fontWeight = FontWeight.Bold, fontSize = 16.sp)
            Text("Datos registrados", color = accent, fontSize = 10.sp)
        }
    }
}

@Composable
private fun PanelCard(title: String, detail: String) {
    Card(shape = RoundedCornerShape(15.dp), colors = CardDefaults.cardColors(containerColor = Panel)) {
        Column(Modifier.fillMaxWidth().padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Text(title, color = Color.White, fontWeight = FontWeight.Bold)
            Text(detail, color = Muted, fontSize = 12.sp)
        }
    }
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

private fun money(value: Long): String {
    val f = NumberFormat.getNumberInstance(Locale("es", "DO")).apply { minimumFractionDigits = 2; maximumFractionDigits = 2 }
    return "RD$ " + f.format(value / 100.0)
}

private fun quantity(value: Long): String = BigDecimal.valueOf(value, 3).stripTrailingZeros().toPlainString()
