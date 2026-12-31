package com.gestiopro.app

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Build
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.listSaver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.snapshots.SnapshotStateList
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.gestiopro.app.data.local.ProductEntity
import com.gestiopro.app.data.local.ProductionBatchEntity
import com.gestiopro.app.data.local.ProductionConsumptionEntity
import java.math.BigDecimal
import java.math.RoundingMode
import java.text.NumberFormat
import java.util.Currency
import java.util.Locale
import java.time.LocalDateTime
import java.util.UUID
import kotlinx.coroutines.launch

internal data class ProductionIngredientDraft(val productId: String, val quantityMilliUnits: Long)

internal val productionIngredientDraftsSaver = listSaver<SnapshotStateList<ProductionIngredientDraft>, String>(
    save = { drafts ->
        drafts.flatMap { draft -> listOf(draft.productId, draft.quantityMilliUnits.toString()) }
    },
    restore = { saved ->
        mutableStateListOf<ProductionIngredientDraft>().apply {
            saved.chunked(2).forEach { pair ->
                if (pair.size == 2) {
                    val quantity = pair[1].toLongOrNull()
                    if (pair[0].isNotBlank() && quantity != null && quantity > 0L) {
                        add(ProductionIngredientDraft(pair[0], quantity))
                    }
                }
            }
        }
    }
)

@Composable
fun ProductionModuleEditor(
    products: List<ProductEntity>,
    onSave: suspend (ProductionBatchEntity, List<ProductionConsumptionEntity>, ProductEntity?) -> Unit
) {
    var recipeMode by rememberSaveable { mutableStateOf(false) }
    var createNewProduct by rememberSaveable { mutableStateOf(false) }
    var newProductName by rememberSaveable { mutableStateOf("") }
    var newProductSku by rememberSaveable { mutableStateOf("") }
    var salePrice by rememberSaveable { mutableStateOf("") }
    var priceByMargin by rememberSaveable { mutableStateOf(false) }
    var profitMargin by rememberSaveable { mutableStateOf("") }
    var formExpanded by rememberSaveable { mutableStateOf(false) }
    var outputProductId by rememberSaveable { mutableStateOf(products.firstOrNull { it.active }?.id.orEmpty()) }
    var outputQuantity by rememberSaveable { mutableStateOf("") }
    var quickCost by rememberSaveable { mutableStateOf("") }
    var additionalCost by rememberSaveable { mutableStateOf("") }
    var notes by rememberSaveable { mutableStateOf("") }
    var ingredientProductId by rememberSaveable { mutableStateOf(products.firstOrNull { it.active && it.id != outputProductId }?.id.orEmpty()) }
    var ingredientQuantity by rememberSaveable { mutableStateOf("") }
    var outputMenu by remember { mutableStateOf(false) }
    var ingredientMenu by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    var saving by remember { mutableStateOf(false) }
    var operationId by rememberSaveable { mutableStateOf(UUID.randomUUID().toString()) }
    val scope = rememberCoroutineScope()
    val ingredients = rememberSaveable(saver = productionIngredientDraftsSaver) { mutableStateListOf<ProductionIngredientDraft>() }

    // Keep production inputs visually consistent with the PrimordiaSyn dark interface.
    val productionFieldColors = androidx.compose.material3.OutlinedTextFieldDefaults.colors(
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

    // Products load asynchronously in the parent screen. If the editor first composes
    // with an empty list, initialize the selectors when inventory data arrives.
    LaunchedEffect(products) {
        val activeProducts = products.filter { it.active }
        if (outputProductId.isBlank()) {
            outputProductId = activeProducts.firstOrNull()?.id.orEmpty()
        }
        if (ingredientProductId.isBlank()) {
            ingredientProductId = activeProducts.firstOrNull { it.id != outputProductId }?.id.orEmpty()
        }
    }

    val output = products.firstOrNull { it.id == outputProductId }
    val outputCostCurrencyCode = output?.costCurrencyCode?.trim()?.uppercase()
        ?: if (createNewProduct) BusinessCurrency.code.trim().uppercase() else null
    val ingredientCost = calculateProductionIngredientCost(
        ingredients.mapNotNull { line ->
            products.firstOrNull { it.id == line.productId }?.let { product ->
                Triple(product.id, product.costCents, line.quantityMilliUnits)
            }
        }
    )

    Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.TopCenter) {
        Column(Modifier.fillMaxWidth().widthIn(max = 760.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Card(
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(19.dp),
            colors = CardDefaults.cardColors(containerColor = Color.Transparent),
            border = BorderStroke(1.dp, Color(0xFF08DFFF).copy(alpha = 0.72f)),
            elevation = CardDefaults.cardElevation(defaultElevation = 8.dp, pressedElevation = 10.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth()
                    .background(
                        Brush.linearGradient(
                            listOf(
                                Color(0xFF08DFFF).copy(alpha = 0.34f),
                                Color(0xFF15506A),
                                Color(0xFF14264B),
                                Color(0xFF281D4B)
                            )
                        )
                    )
                    .padding(horizontal = 16.dp, vertical = 15.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(13.dp)
            ) {
                androidx.compose.foundation.layout.Box(
                    Modifier.size(46.dp)
                        .background(
                            Brush.linearGradient(
                                listOf(Color(0xFF08DFFF).copy(alpha = 0.32f), Color(0xFF08DFFF).copy(alpha = 0.09f))
                            ),
                            RoundedCornerShape(14.dp)
                        )
                        .then(Modifier),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(Icons.Filled.Build, contentDescription = null, tint = Color(0xFF08DFFF), modifier = Modifier.size(25.dp))
                }
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text(
                        "PRODUCCIÓN PROPIA",
                        style = MaterialTheme.typography.titleLarge,
                        fontWeight = FontWeight.ExtraBold,
                        color = Color.White,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        "Fabricación, recetas y control de lotes",
                        color = Color(0xFF9BEFFF),
                        style = MaterialTheme.typography.bodySmall,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        "Registra lotes y consulta su impacto en inventario y costos.",
                        color = Color(0xFFB9C9E8),
                        style = MaterialTheme.typography.bodySmall,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                androidx.compose.foundation.layout.Box(
                    Modifier.widthIn(min = 3.dp).height(38.dp)
                        .background(
                            Brush.verticalGradient(listOf(Color(0xFF08DFFF), Color(0xFF08DFFF).copy(alpha = 0.12f))),
                            RoundedCornerShape(3.dp)
                        )
                )
            }
        }
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(if (recipeMode) "Modo: por receta" else "Modo: producción rápida", color = Color.White, fontWeight = FontWeight.SemiBold)
                Text(
                    output?.name?.let { "Producto: $it" } ?: "Selecciona el producto al abrir el formulario",
                    color = Color(0xFFB9C9E8),
                    style = MaterialTheme.typography.bodySmall,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
            }
            androidx.compose.material3.OutlinedButton(
                onClick = { formExpanded = !formExpanded },
                shape = RoundedCornerShape(13.dp),
                border = BorderStroke(1.dp, Color(0xFF08DFFF)),
                colors = androidx.compose.material3.ButtonDefaults.outlinedButtonColors(contentColor = Color.White)
            ) { Text(if (formExpanded) "Ocultar" else "Nueva producción") }
        }
        if (formExpanded) {
        FlowRow(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            FilterChip(
                selected = !recipeMode,
                onClick = { recipeMode = false; error = null },
                label = { Text("Producción rápida") },
                shape = RoundedCornerShape(13.dp),
                colors = androidx.compose.material3.FilterChipDefaults.filterChipColors(
                    containerColor = Color(0xFF0A1730),
                    labelColor = Color(0xFFB9C9E8),
                    selectedContainerColor = Color(0xFF08DFFF).copy(alpha = 0.22f),
                    selectedLabelColor = Color.White
                ),
                border = androidx.compose.material3.FilterChipDefaults.filterChipBorder(
                    enabled = true,
                    selected = !recipeMode,
                    borderColor = Color(0xFF496486),
                    selectedBorderColor = Color(0xFF08DFFF)
                )
            )
            FilterChip(
                selected = recipeMode,
                onClick = { recipeMode = true; error = null },
                label = { Text("Por receta") },
                shape = RoundedCornerShape(13.dp),
                colors = androidx.compose.material3.FilterChipDefaults.filterChipColors(
                    containerColor = Color(0xFF0A1730),
                    labelColor = Color(0xFFB9C9E8),
                    selectedContainerColor = Color(0xFF08DFFF).copy(alpha = 0.22f),
                    selectedLabelColor = Color.White
                ),
                border = androidx.compose.material3.FilterChipDefaults.filterChipBorder(
                    enabled = true,
                    selected = recipeMode,
                    borderColor = Color(0xFF496486),
                    selectedBorderColor = Color(0xFF08DFFF)
                )
            )
        }
        Text(if (recipeMode) "Por receta: descuenta automáticamente ingredientes del inventario y suma los costos adicionales al lote." else "Producción rápida: registra la cantidad y el costo total del lote. No descuenta ingredientes del inventario.", style = MaterialTheme.typography.bodySmall)
        Card(
            colors = CardDefaults.cardColors(containerColor = Color.Transparent),
            border = BorderStroke(1.dp, Color(0xFF08DFFF).copy(alpha = 0.92f)),
            shape = RoundedCornerShape(22.dp),
            elevation = CardDefaults.cardElevation(defaultElevation = 10.dp)
        ) {
            Column(
                Modifier.fillMaxWidth()
                    .background(Brush.linearGradient(listOf(Color(0xFF103B55), Color(0xFF0A1730), Color(0xFF21183F))))
                    .padding(14.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Text("Producto terminado", fontWeight = FontWeight.SemiBold)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    FilterChip(selected = !createNewProduct, onClick = { createNewProduct = false; if (outputProductId.isBlank()) outputProductId = products.firstOrNull { it.active }?.id.orEmpty(); error = null }, label = { Text("Producto existente") })
                    FilterChip(selected = createNewProduct, onClick = { createNewProduct = true; outputProductId = ""; error = null }, label = { Text("Crear producto nuevo") })
                }
                if (createNewProduct) {
                    OutlinedTextField(value = newProductName, onValueChange = { newProductName = it; error = null }, label = { Text("Nombre del producto") }, modifier = Modifier.fillMaxWidth(), singleLine = true, colors = productionFieldColors)
                    OutlinedTextField(value = newProductSku, onValueChange = { newProductSku = it; error = null }, label = { Text("Código SKU único") }, modifier = Modifier.fillMaxWidth(), singleLine = true, colors = productionFieldColors)
                } else {
                androidx.compose.material3.OutlinedButton(
                    onClick = { outputMenu = true },
                    enabled = products.any { it.active },
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(13.dp),
                    border = BorderStroke(1.dp, Color(0xFF08DFFF).copy(alpha = 0.75f)),
                    colors = androidx.compose.material3.ButtonDefaults.outlinedButtonColors(contentColor = Color.White)
                ) {
                    Text(output?.name ?: "Seleccionar producto", maxLines = 2, softWrap = true, textAlign = androidx.compose.ui.text.style.TextAlign.Center)
                }
                DropdownMenu(expanded = outputMenu, onDismissRequest = { outputMenu = false }) {
                    products.filter { it.active }.forEach { product ->
                        DropdownMenuItem(text = { Text(product.name, maxLines = 2, softWrap = true, overflow = TextOverflow.Ellipsis) }, onClick = {
                            if (ingredients.any { it.productId == product.id }) {
                                error = "Este producto ya está agregado como ingrediente. Quítalo de la receta antes de seleccionarlo como producto terminado."
                            } else {
                                outputProductId = product.id
                                if (ingredientProductId == product.id) ingredientProductId = products.firstOrNull { it.active && it.id != product.id }?.id.orEmpty()
                                error = null
                            }
                            outputMenu = false
                        })
                    }
                }
                }
                OutlinedTextField(
                    shape = RoundedCornerShape(14.dp),
                    colors = productionFieldColors,
                    value = outputQuantity,
                    onValueChange = { outputQuantity = it; error = null },
                    label = { Text("Cantidad fabricada") },
                    supportingText = { Text("Admite hasta 3 decimales, por ejemplo 100 o 2.500.") },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                    modifier = Modifier.fillMaxWidth(),
                    singleLine = true
                )
                if (!recipeMode) {
                    OutlinedTextField(
                    shape = RoundedCornerShape(14.dp),
                    colors = productionFieldColors,
                        value = quickCost,
                        onValueChange = { quickCost = it; error = null },
                        label = { Text("Costo total de este lote (${outputCostCurrencyCode ?: "moneda no identificada"})", maxLines = 2, softWrap = true, overflow = TextOverflow.Ellipsis) },
                        supportingText = { Text("Incluye ingredientes, envases y otros costos de fabricación. No registres esos mismos importes otra vez como gastos.") },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                        modifier = Modifier.fillMaxWidth(),
                        singleLine = true
                    )
                } else {
                    Spacer(Modifier.height(2.dp))
                    Text("Ingredientes consumidos", fontWeight = FontWeight.SemiBold)
                    Text("Selecciona cada ingrediente que ya esté registrado en Inventario. PrimordiaSyn usará su costo promedio y descontará sus existencias.")
                    androidx.compose.material3.OutlinedButton(
                        onClick = { ingredientMenu = true },
                        enabled = products.any { it.active && it.id != outputProductId },
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(13.dp),
                        border = BorderStroke(1.dp, Color(0xFF08DFFF).copy(alpha = 0.75f)),
                        colors = androidx.compose.material3.ButtonDefaults.outlinedButtonColors(contentColor = Color.White)
                    ) {
                        Text(products.firstOrNull { it.id == ingredientProductId }?.name ?: "Seleccionar ingrediente", maxLines = 2, softWrap = true, textAlign = androidx.compose.ui.text.style.TextAlign.Center)
                    }
                    DropdownMenu(expanded = ingredientMenu, onDismissRequest = { ingredientMenu = false }) {
                        products.filter { it.active && it.id != outputProductId }.forEach { product ->
                            DropdownMenuItem(text = { Text("${product.name} · Stock ${product.stockMilliUnits / 1000.0}", maxLines = 2, softWrap = true, overflow = TextOverflow.Ellipsis) }, onClick = {
                                ingredientProductId = product.id
                                ingredientMenu = false
                            })
                        }
                    }
                    OutlinedTextField(
                    shape = RoundedCornerShape(14.dp),
                    colors = productionFieldColors,
                        value = ingredientQuantity,
                        onValueChange = { ingredientQuantity = it; error = null },
                        label = { Text("Cantidad de ingrediente utilizada", maxLines = 2, softWrap = true, overflow = TextOverflow.Ellipsis) },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                        modifier = Modifier.fillMaxWidth(),
                        singleLine = true
                    )
                    Button(onClick = {
                        try {
                            val qty = parseProductionQuantity(ingredientQuantity, "cantidad utilizada del ingrediente")
                            require(qty > 0L) { "La cantidad del ingrediente debe ser mayor que cero." }
                            val product = products.firstOrNull { it.id == ingredientProductId && it.active }
                                ?: throw IllegalArgumentException("Selecciona un ingrediente válido.")
                            require(product.costCents > 0L) { "El costo promedio de ${product.name} no está configurado. Corrige el costo del ingrediente antes de usarlo." }
                            val ingredientCurrencyCode = product.costCurrencyCode?.trim()?.uppercase()
                            require(!ingredientCurrencyCode.isNullOrBlank()) {
                                "La moneda del costo de ${product.name} no está identificada. Corrige el producto antes de usarlo en producción."
                            }
                            require(!outputCostCurrencyCode.isNullOrBlank()) {
                                "La moneda del costo del producto terminado no está identificada. Corrige el producto antes de fabricar."
                            }
                            require(ingredientCurrencyCode == outputCostCurrencyCode) {
                                "No puedes combinar ${ingredientCurrencyCode} con ${outputCostCurrencyCode} en la misma receta. Usa costos en una sola moneda."
                            }
                            val current = ingredients.filter { it.productId == product.id }.sumOf { it.quantityMilliUnits }
                            require(current + qty <= product.stockMilliUnits) {
                                "No hay suficiente existencia de ${product.name}. Disponible: ${product.stockMilliUnits / 1000.0}."
                            }
                            ingredients.add(ProductionIngredientDraft(product.id, qty))
                            ingredientQuantity = ""
                            error = null
                        } catch (failure: Exception) {
                            error = failure.message ?: "No se pudo agregar el ingrediente."
                        }
                    }, modifier = Modifier.fillMaxWidth(), shape = RoundedCornerShape(13.dp), colors = androidx.compose.material3.ButtonDefaults.buttonColors(containerColor = Color(0xFF176B91), contentColor = Color.White)) { Text("Agregar ingrediente", fontWeight = FontWeight.SemiBold, maxLines = 2, softWrap = true, textAlign = androidx.compose.ui.text.style.TextAlign.Center) }
                    ingredients.forEachIndexed { index, line ->
                        val product = products.firstOrNull { it.id == line.productId }
                        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween) {
                            Column(Modifier.weight(1f)) {
                                Text(
                                    product?.name ?: "Ingrediente",
                                    fontWeight = FontWeight.Medium,
                                    maxLines = 2,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Text(
                                    "Cantidad: ${line.quantityMilliUnits / 1000.0}",
                                    style = MaterialTheme.typography.bodySmall,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                if (product != null) {
                                    val lineCost = BigDecimal.valueOf(product.costCents)
                                        .multiply(BigDecimal.valueOf(line.quantityMilliUnits))
                                        .divide(BigDecimal.valueOf(1000L), 0, RoundingMode.HALF_UP)
                                        .longValueExact()
                                    Text(
                                        "Costo unitario: ${formatProductionMoney(product.costCents, product.costCurrencyCode)} · Total: ${formatProductionMoney(lineCost, product.costCurrencyCode)}",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        maxLines = 2,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    Text(
                                        "Existencia actual: ${product.stockMilliUnits / 1000.0}",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                            }
                            TextButton(
                                onClick = { ingredients.removeAt(index) },
                                colors = androidx.compose.material3.ButtonDefaults.textButtonColors(contentColor = Color(0xFFFF7185))
                            ) { Text("Quitar", maxLines = 1, softWrap = false, overflow = TextOverflow.Ellipsis) }
                        }
                    }
                    val additionalCostError = additionalCost.trim().takeIf { it.isNotEmpty() }?.let {
                        runCatching { parseProductionMoney(it) }.exceptionOrNull()?.message
                    }
                    OutlinedTextField(
                    shape = RoundedCornerShape(14.dp),
                    colors = productionFieldColors,
                        value = additionalCost,
                        onValueChange = { additionalCost = it; error = null },
                        label = { Text("Otros costos del lote (${outputCostCurrencyCode ?: "moneda no identificada"}), opcional", maxLines = 2, softWrap = true, overflow = TextOverflow.Ellipsis) },
                        supportingText = {
                            Text(
                                additionalCostError ?: "Mano de obra, electricidad, envases u otros costos no registrados como ingredientes.",
                                color = if (additionalCostError != null) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        },
                        isError = additionalCostError != null,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                        modifier = Modifier.fillMaxWidth(),
                        singleLine = true
                    )
                    val extraCost = additionalCost.trim().takeIf { it.isNotEmpty() }?.let {
                        runCatching { parseProductionMoney(it) }.getOrNull()
                    }
                    Text("Costo calculado de ingredientes: ${formatProductionMoney(ingredientCost, outputCostCurrencyCode)}", fontWeight = FontWeight.SemiBold)
                    if (additionalCostError == null) {
                        Text("Costo total estimado: ${formatProductionMoney(ingredientCost + (extraCost ?: 0L), outputCostCurrencyCode)}", fontWeight = FontWeight.Bold)
                    } else {
                        Text("Corrige los otros costos para calcular el total estimado.", color = MaterialTheme.colorScheme.error)
                    }
                }
                if (createNewProduct) {
                    Text("Precio de venta independiente del costo de fabricación", fontWeight = FontWeight.SemiBold)
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        FilterChip(selected = !priceByMargin, onClick = { priceByMargin = false; error = null }, label = { Text("Precio manual") })
                        FilterChip(selected = priceByMargin, onClick = { priceByMargin = true; error = null }, label = { Text("Calcular por margen") })
                    }
                    if (priceByMargin) {
                        OutlinedTextField(value = profitMargin, onValueChange = { profitMargin = it; error = null }, label = { Text("Margen de ganancia (%)") }, supportingText = { Text("Escribe el margen que deseas aplicar; no se establece uno automáticamente.") }, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal), modifier = Modifier.fillMaxWidth(), singleLine = true, colors = productionFieldColors)
                    } else {
                        OutlinedTextField(value = salePrice, onValueChange = { salePrice = it; error = null }, label = { Text("Precio de venta ("+BusinessCurrency.symbol()+")") }, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal), modifier = Modifier.fillMaxWidth(), singleLine = true, colors = productionFieldColors)
                    }
                    val quantityPreview = outputQuantity.takeIf { it.isNotBlank() }?.let { runCatching { parseProductionQuantity(it) }.getOrNull() }
                    val totalCostPreview = if (recipeMode) {
                        val extra = additionalCost.takeIf { it.isNotBlank() }?.let { runCatching { parseProductionMoney(it) }.getOrNull() }
                        if (additionalCost.isNotBlank() && extra == null) null else runCatching { Math.addExact(ingredientCost, extra ?: 0L) }.getOrNull()
                    } else quickCost.takeIf { it.isNotBlank() }?.let { runCatching { parseProductionMoney(it) }.getOrNull() }
                    val unitCostPreview = if (quantityPreview != null && totalCostPreview != null && totalCostPreview > 0L) {
                        runCatching { calculateProductionUnitCostCents(totalCostPreview, quantityPreview) }.getOrNull()
                    } else null
                    val salePricePreview = unitCostPreview?.let { unitCost ->
                        if (priceByMargin) profitMargin.takeIf { it.isNotBlank() }?.let {
                            runCatching { calculateProductionSalePriceCents(unitCost, parseProductionPercent(it)) }.getOrNull()
                        } else salePrice.takeIf { it.isNotBlank() }?.let { runCatching { parseProductionMoney(it) }.getOrNull() }
                    }
                    if (unitCostPreview != null) {
                        Text("Costo unitario de producción: ${formatProductionMoney(unitCostPreview, outputCostCurrencyCode)}", fontWeight = FontWeight.SemiBold)
                    }
                    val salePriceCurrencyCode = if (createNewProduct) BusinessCurrency.code else output?.priceCurrencyCode
                    if (salePricePreview != null) {
                        Text("Precio de venta: ${formatProductionMoney(salePricePreview, salePriceCurrencyCode)}", fontWeight = FontWeight.SemiBold)
                        if (unitCostPreview == null) {
                            Text(
                                "Ganancia no calculada: falta un costo unitario válido.",
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        } else if (productionProfitCurrenciesMatch(outputCostCurrencyCode, salePriceCurrencyCode)) {
                            Text(
                                "Ganancia estimada por unidad: ${formatProductionMoney(salePricePreview - unitCostPreview, outputCostCurrencyCode)}",
                                color = if (salePricePreview >= unitCostPreview) Color(0xFF73E6B1) else Color(0xFFFF8A9A),
                                fontWeight = FontWeight.Bold
                            )
                        } else {
                            Text(
                                "Ganancia no comparable: precio en ${salePriceCurrencyCode ?: "moneda no identificada"} y costo en ${outputCostCurrencyCode ?: "moneda no identificada"}. No se realiza conversión automática.",
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }
                OutlinedTextField(
                    shape = RoundedCornerShape(14.dp),
                    colors = productionFieldColors,
                    value = notes,
                    onValueChange = { notes = it.take(2000) },
                    label = { Text("Notas del lote (opcional)") },
                    modifier = Modifier.fillMaxWidth()
                )
                if (error != null) {
                    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Text("No se pudo completar el registro", color = MaterialTheme.colorScheme.error, fontWeight = FontWeight.SemiBold)
                        Text(error!!, color = MaterialTheme.colorScheme.error)
                    }
                }
                Button(
                    onClick = {
                        if (!saving) {
                            saving = true
                            scope.launch {
                                try {
                                    val quantity = parseProductionQuantity(outputQuantity, "cantidad fabricada")
                                    if (!createNewProduct) {
                                        require(output != null && output.active) { "Selecciona un producto terminado activo." }
                                        require(output.stockMilliUnits == 0L || output.costCents > 0L) { "El costo del inventario actual no está configurado. Corrígelo antes de fabricar más unidades." }
                                    } else {
                                        require(newProductName.isNotBlank()) { "Escribe el nombre del producto nuevo." }
                                        require(newProductSku.isNotBlank()) { "Escribe un código SKU único." }
                                        require(products.none { it.sku.equals(newProductSku.trim(), ignoreCase = true) }) { "Ese código SKU ya está registrado." }
                                    }
                                    require(quantity > 0L) { "La cantidad fabricada debe ser mayor que cero." }
                                    val extraCost = if (recipeMode && additionalCost.isNotBlank()) parseProductionMoney(additionalCost) else 0L
                                    val totalCost = if (recipeMode) Math.addExact(ingredientCost, extraCost) else parseProductionMoney(quickCost)
                                    require(totalCost > 0L) { "El costo total debe ser mayor que cero para calcular una ganancia real." }
                                    if (recipeMode) {
                                        require(ingredients.isNotEmpty()) { "Agrega al menos un ingrediente." }
                                        require(!outputCostCurrencyCode.isNullOrBlank()) {
                                            "La moneda del costo del producto terminado no está identificada."
                                        }
                                        require(ingredients.all { line ->
                                            products.firstOrNull { it.id == line.productId }?.costCurrencyCode
                                                ?.trim()?.uppercase() == outputCostCurrencyCode
                                        }) {
                                            "Todos los ingredientes y el producto terminado deben usar la misma moneda de costo."
                                        }
                                    }
                                    val batchId = UUID.randomUUID().toString()
                                    val createdAt = LocalDateTime.now().toString()
                                    val unitCostEstimate = calculateProductionUnitCostCents(totalCost, quantity)
                                    val configuredSalePrice = if (!createNewProduct) 0L else if (priceByMargin) {
                                        calculateProductionSalePriceCents(unitCostEstimate, parseProductionPercent(profitMargin))
                                    } else parseProductionMoney(salePrice)
                                    if (createNewProduct) require(configuredSalePrice > 0L) { "El precio de venta debe ser mayor que cero." }
                                    val newProduct = if (createNewProduct) ProductEntity(
                                        id = UUID.randomUUID().toString(), sku = newProductSku.trim(),
                                        name = newProductName.trim(), costCents = 0L,
                                        priceCents = configuredSalePrice, stockMilliUnits = 0L,
                                        active = true, updatedAt = createdAt,
                                        costCurrencyCode = BusinessCurrency.code,
                                        priceCurrencyCode = BusinessCurrency.code
                                    ) else null
                                    val batch = ProductionBatchEntity(
                                        id = batchId,
                                        operationId = operationId,
                                        productId = newProduct?.id ?: output!!.id,
                                        quantityMilliUnits = quantity,
                                        totalCostCents = if (recipeMode) 0L else totalCost,
                                        unitCostCents = 0L,
                                        additionalCostCents = extraCost,
                                        mode = if (recipeMode) "recipe" else "quick",
                                        notes = notes.trim(),
                                        createdAt = createdAt
                                    )
                                    val lines = ingredients.map { line ->
                                        ProductionConsumptionEntity(
                                            id = UUID.randomUUID().toString(),
                                            batchId = batchId,
                                            productId = line.productId,
                                            quantityMilliUnits = line.quantityMilliUnits,
                                            unitCostCents = 0L,
                                            totalCostCents = 0L
                                        )
                                    }
                                    onSave(batch, lines, newProduct)
                                    outputQuantity = ""
                                    if (createNewProduct) {
                                        newProductName = ""; newProductSku = ""; salePrice = ""; profitMargin = ""
                                    }
                                    quickCost = ""
                                    additionalCost = ""
                                    notes = ""
                                    ingredients.clear()
                                    operationId = UUID.randomUUID().toString()
                                    error = null
                                    formExpanded = false
                                } catch (cancelled: kotlinx.coroutines.CancellationException) {
                                    throw cancelled
                                } catch (failure: Exception) {
                                    error = failure.message ?: "No se pudo registrar el lote."
                                } finally {
                                    saving = false
                                }
                            }
                        }
                    },
                    modifier = Modifier.fillMaxWidth(),
                    enabled = (createNewProduct || products.any { it.active }) && !saving,
                    shape = RoundedCornerShape(14.dp),
                    border = BorderStroke(1.dp, Color(0xFF08DFFF).copy(alpha = 0.58f)),
                    colors = androidx.compose.material3.ButtonDefaults.buttonColors(
                        containerColor = Color(0xFF087FA8),
                        contentColor = Color.White,
                        disabledContainerColor = Color(0xFF087FA8).copy(alpha = 0.42f),
                        disabledContentColor = Color(0xFFB9C9E8)
                    )
                ) { Text(if (saving) "Registrando..." else "Registrar producción", maxLines = 2, softWrap = true, textAlign = androidx.compose.ui.text.style.TextAlign.Center, fontWeight = FontWeight.SemiBold) }
            }
        }
        }
        Text("Importante: los ingredientes deben registrarse como productos de inventario para controlar sus existencias. Los costos consumidos pasan al costo del producto fabricado; no se crea un gasto duplicado.")
        }
    }
}

internal fun parseProductionQuantity(value: String, fieldLabel: String = "cantidad"): Long {
    val normalized = value.trim().replace(",", ".")
    require(normalized.matches(Regex("\\d+(?:\\.\\d{1,3})?"))) {
        "Escribe una $fieldLabel válida con máximo 3 decimales, sin separadores de miles."
    }
    val parsed = BigDecimal(normalized)
    require(parsed > BigDecimal.ZERO) { "La cantidad debe ser mayor que cero." }
    return parsed.movePointRight(3).longValueExact()
}

internal fun calculateProductionUnitCostCents(totalCostCents: Long, quantityMilliUnits: Long): Long {
    require(totalCostCents > 0L && quantityMilliUnits > 0L) { "El costo total y la cantidad deben ser mayores que cero." }
    return BigDecimal.valueOf(totalCostCents)
        .multiply(BigDecimal.valueOf(1000L))
        .divide(BigDecimal.valueOf(quantityMilliUnits), 0, RoundingMode.HALF_UP)
        .longValueExact()
}

internal fun calculateProductionSalePriceCents(unitCostCents: Long, marginBasisPoints: Long): Long {
    require(unitCostCents > 0L && marginBasisPoints >= 0L) { "El costo unitario y el margen no son válidos." }
    return BigDecimal.valueOf(unitCostCents)
        .multiply(BigDecimal.valueOf(10_000L + marginBasisPoints))
        .divide(BigDecimal.valueOf(10_000L), 0, RoundingMode.HALF_UP)
        .longValueExact()
}

internal fun parseProductionPercent(value: String): Long {
    val normalized = value.trim().replace(",", ".")
    require(normalized.matches(Regex("\\d+(?:\\.\\d{1,2})?"))) { "Escribe un margen válido con máximo 2 decimales." }
    val parsed = BigDecimal(normalized)
    require(parsed >= BigDecimal.ZERO && parsed <= BigDecimal("10000")) { "El margen debe estar entre 0 y 10000 por ciento." }
    return parsed.movePointRight(2).longValueExact()
}

internal fun parseProductionMoney(value: String): Long {
    val normalized = value.trim().replace(",", ".")
    require(normalized.matches(Regex("\\d+(?:\\.\\d{1,2})?"))) {
        "Escribe un importe válido con máximo 2 decimales, sin separadores de miles."
    }
    val parsed = BigDecimal(normalized)
    require(parsed > BigDecimal.ZERO) { "El costo debe ser mayor que cero." }
    return parsed.movePointRight(2).longValueExact()
}


internal fun productionProfitCurrenciesMatch(costCurrencyCode: String?, priceCurrencyCode: String?): Boolean {
    val cost = costCurrencyCode?.trim()?.uppercase(Locale.ROOT)
    val price = priceCurrencyCode?.trim()?.uppercase(Locale.ROOT)
    return !cost.isNullOrBlank() && cost == price
}

internal fun formatProductionMoney(cents: Long, currencyCode: String?): String {
    val amount = NumberFormat.getNumberInstance(Locale.getDefault()).apply {
        minimumFractionDigits = 2
        maximumFractionDigits = 2
    }.format(BigDecimal.valueOf(cents, 2))
    val normalizedCode = currencyCode?.trim()?.uppercase(Locale.ROOT)
    val currency = normalizedCode?.let { runCatching { Currency.getInstance(it) }.getOrNull() }
    return if (currency == null) "Moneda no identificada · $amount"
    else "${currency.getSymbol(Locale.getDefault())} $amount ($normalizedCode)"
}

/**
 * Mirrors the DAO's recipe costing: combine every ingredient's quantities first,
 * then round that product's total cost once. This prevents cent differences
 * when the same ingredient is added in multiple lines.
 */
internal fun calculateProductionIngredientCost(lines: List<Triple<String, Long, Long>>): Long {
    var total = 0L
    lines.groupBy { it.first }.forEach { (productId, productLines) ->
        val unitCosts = productLines.map { it.second }.distinct()
        require(unitCosts.size == 1) { "El costo del ingrediente cambió durante el cálculo: $productId." }
        val quantity = productLines.fold(0L) { sum, line -> Math.addExact(sum, line.third) }
        require(quantity > 0L) { "La cantidad del ingrediente debe ser mayor que cero." }
        val productCost = BigDecimal.valueOf(unitCosts.single())
            .multiply(BigDecimal.valueOf(quantity))
            .divide(BigDecimal.valueOf(1000L), 0, RoundingMode.HALF_UP)
            .longValueExact()
        total = Math.addExact(total, productCost)
    }
    return total
}
