package com.gestiopro.app.data.local

import java.math.BigDecimal
import java.time.LocalDate
import com.gestiopro.app.domain.calculateNetCashFlowCents
import com.gestiopro.app.domain.calculateOperatingResultCents


/** Builds the complete sale receipt text independently of Android/WhatsApp intents. */
fun saleInvoiceMessage(
    businessName: String,
    ownerName: String = "",
    businessPhone: String = "",
    address: String = "",
    taxId: String = "",
    email: String = "",
    businessWhatsapp: String = "",
    customerName: String,
    saleReference: String,
    saleDate: String,
    detail: String = "",
    subtotalCents: Long,
    discountCents: Long,
    deliveryCents: Long,
    totalCents: Long,
    paidCents: Long,
    balanceCents: Long,
    dueDate: String? = null,
    money: (Long) -> String
): String {
    require(subtotalCents >= 0L) { "El subtotal no puede ser negativo." }
    require(discountCents in 0L..subtotalCents) { "El descuento debe estar entre cero y el subtotal." }
    require(deliveryCents >= 0L) { "El delivery no puede ser negativo." }
    val expectedTotal = Math.addExact(subtotalCents - discountCents, deliveryCents)
    require(totalCents == expectedTotal) { "El total de la factura no coincide con subtotal, descuento y delivery." }
    require(paidCents in 0L..totalCents) { "El importe pagado está fuera del total de la factura." }
    require(balanceCents == totalCents - paidCents) { "El saldo pendiente no coincide con total menos pagado." }
    return buildString {
        append("FACTURA / RECIBO · ${businessName.ifBlank { "PrimordiaSyn" }}\n")
        if (ownerName.isNotBlank()) append("Atendido por: $ownerName\n")
        if (businessPhone.isNotBlank()) append("Tel.: $businessPhone\n")
        if (address.isNotBlank()) append("$address\n")
        if (taxId.isNotBlank()) append("RNC: $taxId\n")
        if (email.isNotBlank()) append("Correo: $email\n")
        if (businessWhatsapp.isNotBlank()) append("WhatsApp del negocio: $businessWhatsapp\n")
        append("\nCliente: ${customerName.ifBlank { "Cliente" }}\n")
        append("Referencia: $saleReference\nFecha: ${saleDate.take(10)}\n")
        if (detail.isNotBlank()) append("\nDETALLE\n$detail\n")
        append("\nRESUMEN DE LA VENTA\n")
        append("Subtotal: ${money(subtotalCents)}\n")
        if (discountCents > 0L) {
            append("Descuento aplicado: -${money(discountCents)}\n")
            append("Subtotal después del descuento: ${money(subtotalCents - discountCents)}\n")
        }
        if (deliveryCents > 0L) append("Delivery: +${money(deliveryCents)}\n")
        append("TOTAL FINAL A PAGAR: ${money(totalCents)}\n")
        append("Pagado: ${money(paidCents)}\nSaldo pendiente: ${money(balanceCents)}")
        if (!dueDate.isNullOrBlank()) append("\nVence: ${dueDate.take(10)}")
        append("\n\nGracias por su compra.")
    }
}


/** Validates an inclusive date range and returns its half-open DAO range. */
fun exclusiveReportDateRange(startInclusive: String, endInclusive: String): Pair<String, String> {
    val start = LocalDate.parse(startInclusive)
    val end = LocalDate.parse(endInclusive)
    require(!end.isBefore(start)) { "La fecha final del reporte no puede ser anterior a la inicial." }
    return start.toString() to end.plusDays(1).toString()
}

/** Returns whether a paged export must request another page. */
fun hasMoreReportPages(pageSize: Int, requestedPageSize: Int): Boolean {
    require(requestedPageSize > 0) { "El tamaño de página debe ser mayor que cero." }
    require(pageSize >= 0) { "El tamaño de página recibido no puede ser negativo." }
    return pageSize == requestedPageSize
}

/** Shared cash-only breakdown used by PDF and CSV summaries. */
fun periodCashBreakdown(report: PeriodReport): List<Pair<String, Long>> = listOf(
    "Cobros en efectivo" to report.cashCollectionsCents,
    "Reembolsos a clientes en efectivo" to report.cashRefundsCents,
    "Pagos a proveedores en efectivo" to report.cashSupplierPaymentsCents,
    "Gastos en efectivo" to report.cashExpensesCents,
    "Reembolsos de proveedores en efectivo" to report.cashSupplierRefundsCents
)


private fun StringBuilder.appendCsvLine(value: String) {
    append(value)
    append("\r\n")
}

/**
 * Returns the currency breakdown for a report. A non-null closing snapshot is authoritative,
 * including an empty snapshot from a legacy close; it must never be rebuilt from live metadata.
 */
data class CurrencyBreakdownLine(
    val currencyCode: String,
    val operationType: String,
    val originalAmount: String,
    val baseAmount: String,
    val baseCurrencyCode: String,
    val recordCount: Int,
    val knownAmountCount: Int
)

fun periodCurrencyBreakdownLines(
    currencyMetadata: List<TransactionCurrencyEntity>,
    closingCurrencySnapshot: List<PeriodClosingCurrencyBreakdownEntity>? = null
): List<CurrencyBreakdownLine> {
    if (closingCurrencySnapshot != null) {
        return closingCurrencySnapshot
            .sortedWith(compareBy<PeriodClosingCurrencyBreakdownEntity> { it.currencyCode }.thenBy { it.referenceType })
            .map { row ->
                val digits = java.util.Currency.getInstance(row.currencyCode).defaultFractionDigits.coerceAtLeast(0)
                CurrencyBreakdownLine(
                    currencyCode = row.currencyCode,
                    operationType = row.referenceType,
                    originalAmount = row.originalAmountMinorUnits?.takeIf { row.knownAmountCount == row.recordCount }
                        ?.let { BigDecimal.valueOf(it, digits).toPlainString() } ?: "NO DISPONIBLE",
                    baseAmount = row.baseAmountCents?.let { BigDecimal.valueOf(it, 2).toPlainString() }
                        ?: "NO DISPONIBLE",
                    baseCurrencyCode = row.baseCurrencyCode.orEmpty(),
                    recordCount = row.recordCount,
                    knownAmountCount = row.knownAmountCount
                )
            }
    }
    return currencyMetadata
        .groupBy { it.currencyCode to it.referenceType }
        .toSortedMap(compareBy<Pair<String, String>> { it.first }.thenBy { it.second })
        .map { (key, rows) ->
            val digits = java.util.Currency.getInstance(key.first).defaultFractionDigits.coerceAtLeast(0)
            val knownOriginal = rows.mapNotNull { it.originalAmountMinorUnits }
            val baseCurrencies = rows.mapNotNull { it.baseCurrencyCode }.distinct()
            val knownBase = rows.mapNotNull { it.baseAmountCents }
            CurrencyBreakdownLine(
                currencyCode = key.first,
                operationType = key.second,
                originalAmount = if (knownOriginal.size == rows.size) {
                    BigDecimal.valueOf(knownOriginal.fold(0L) { total, value -> Math.addExact(total, value) }, digits).toPlainString()
                } else "NO DISPONIBLE",
                baseAmount = if (knownBase.size == rows.size && baseCurrencies.size == 1) {
                    BigDecimal.valueOf(knownBase.fold(0L) { total, value -> Math.addExact(total, value) }, 2).toPlainString()
                } else "NO DISPONIBLE",
                baseCurrencyCode = baseCurrencies.singleOrNull().orEmpty(),
                recordCount = rows.size,
                knownAmountCount = knownOriginal.size
            )
        }
}

/** Returns the month only when the selected report range is exactly one full calendar month. */
fun closedMonthForReportRange(startInclusive: String, endInclusive: String): String? {
    val start = LocalDate.parse(startInclusive)
    val end = LocalDate.parse(endInclusive)
    if (end.isBefore(start)) return null
    return start.takeIf {
        it.dayOfMonth == 1 &&
            end.year == it.year &&
            end.month == it.month &&
            end.dayOfMonth == it.lengthOfMonth()
    }?.toString()?.take(7)
}

/** Builds an RFC-4180-compatible CSV snapshot of the monthly report. */
fun monthlyReportCsv(month: String, report: PeriodReport, profit: PeriodProfit, currencyCode: String = "DOP", currencyMetadata: List<TransactionCurrencyEntity> = emptyList(), closingCurrencySnapshot: List<PeriodClosingCurrencyBreakdownEntity>? = null): String {
    fun amount(cents: Long): String = BigDecimal.valueOf(cents, 2).toPlainString()
    val cashNet = calculateNetCashFlowCents(
        report.cashCollectionsCents, report.cashRefundsCents, report.cashSupplierPaymentsCents,
        report.cashExpensesCents, report.cashSupplierRefundsCents
    )
    return buildString {
        appendCsvLine("Concepto,Período,Importe (${currencyCode})")
        appendCsvLine("Ventas netas," + csvTextCell(month) + "," + amount(report.salesCents))
        appendCsvLine("Cobros recibidos," + csvTextCell(month) + "," + amount(report.collectionsCents))
        appendCsvLine("Compras netas (después de devoluciones)," + csvTextCell(month) + "," + amount(report.purchasesCents))
        appendCsvLine("Pagos a proveedores," + csvTextCell(month) + "," + amount(report.supplierPaymentsCents))
        appendCsvLine("Reembolsos recibidos de proveedores," + csvTextCell(month) + "," + amount(report.supplierRefundsCents))
        appendCsvLine("Gastos operativos," + csvTextCell(month) + "," + amount(report.expensesCents))
        appendCsvLine("Reembolsos a clientes," + csvTextCell(month) + "," + amount(report.refundsCents))
        periodCashBreakdown(report).forEach { (label, cents) ->
            appendCsvLine(csvTextCell(label) + "," + csvTextCell(month) + "," + amount(cents))
        }
        appendCsvLine("Flujo neto de caja," + csvTextCell(month) + "," + amount(cashNet))
        appendCsvLine("Saldo inicial de caja," + csvTextCell(report.cashOpeningBusinessDate ?: "NO CONFIGURADO") + "," + if (report.cashOpeningConfigured) amount(report.cashOpeningBalanceCents) else csvCell("NO CONFIGURADO"))
        appendCsvLine("Efectivo disponible," + csvTextCell(report.cashOpeningBusinessDate ?: "NO CONFIGURADO") + "," + if (report.cashOpeningConfigured) amount(report.cashAvailableCents) else csvCell("NO CONFIGURADO"))
        appendCsvLine("Utilidad bruta estimada," + csvTextCell(month) + "," + if (profit.profitReliable) amount(profit.grossProfitCents) else csvCell("NO DISPONIBLE"))
        appendCsvLine("Resultado después de gastos registrados," + csvTextCell(month) + "," + if (profit.profitReliable) amount(calculateOperatingResultCents(profit.grossProfitCents, report.expensesCents)) else csvCell("NO DISPONIBLE"))
        appendCsvLine("Saldo por cobrar al cierre del período," + csvTextCell(month) + "," + amount(report.receivablesCents))
        appendCsvLine("Saldo por pagar al cierre del período," + csvTextCell(month) + "," + amount(report.payablesCents))
        appendCsvLine("Nota," + csvCell("Resultado después de gastos no incluye impuestos ni costos no registrados; utilidad no disponible si faltan costos históricos") + ",")
        val currencyLines = periodCurrencyBreakdownLines(currencyMetadata, closingCurrencySnapshot)
        if (currencyLines.isNotEmpty()) {
            appendCsvLine("")
            appendCsvLine("Operaciones por moneda original,Período,Importe original,Moneda,Equivalente base,Moneda base,Registros,Importes conocidos")
            currencyLines.forEach { row ->
                appendCsvLine(listOf(
                    csvTextCell(row.operationType),
                    csvTextCell(month),
                    csvCell(row.originalAmount),
                    csvCell(row.currencyCode),
                    csvCell(row.baseAmount),
                    csvCell(row.baseCurrencyCode),
                    csvCell(row.recordCount.toString()),
                    csvCell(row.knownAmountCount.toString())
                ).joinToString(","))
            }
        }
    }
}

/** CSV export for audited stock movements; quantities remain numeric cells. */
fun inventoryMovementsCsv(
    rows: List<InventoryMovementReportRow>,
    currencyCode: String = "DOP",
    includeHeader: Boolean = true
): String {
    fun quantity(milliUnits: Long) = BigDecimal.valueOf(milliUnits, 3).stripTrailingZeros().toPlainString()
    return buildString {
        if (includeHeader) {
            appendCsvLine("Fecha,Producto,SKU,Tipo,Dirección,Cantidad,Existencia anterior,Existencia posterior,Referencia,Costo anterior (${currencyCode}),Costo posterior (${currencyCode})")
        }
        rows.forEach { row ->
            appendCsvLine(listOf(
                row.createdAt, row.productName, row.sku, row.movementType, row.direction,
                quantity(row.quantityMilliUnits), quantity(row.balanceBeforeMilliUnits),
                quantity(row.balanceAfterMilliUnits), row.reference,
                row.costBeforeCents?.let { BigDecimal.valueOf(it, 2).toPlainString() } ?: "",
                row.costAfterCents?.let { BigDecimal.valueOf(it, 2).toPlainString() } ?: ""
            ).mapIndexed { index, value ->
                if (index in 0..4 || index == 8) csvTextCell(value) else csvCell(value)
            }.joinToString(","))
        }
    }
}

/** Invoice-level receivables aging export; overdue days are supplied by the DAO's due-date calculation. */
fun receivablesAgingCsv(rows: List<ReceivableAgingRow>, calculatedAt: String, currencyCode: String = "DOP"): String {
    fun amount(cents: Long) = BigDecimal.valueOf(cents, 2).toPlainString()
    return buildString {
        appendCsvLine("Fecha de cálculo,Cliente,Tipo de saldo,Referencia,Fecha de registro o venta,Fecha de vencimiento o saldo inicial,Total (${currencyCode}),Abonado (${currencyCode}),Saldo pendiente (${currencyCode}),Días de mora o antigüedad,Estado")
        rows.forEach { row ->
            val status = when {
                row.sourceType == "Saldo inicial" && row.overdueDays > 0 -> "Antigüedad"
                row.sourceType == "Saldo inicial" -> "Saldo inicial reciente"
                row.dueDate == null -> "Sin fecha de vencimiento"
                row.overdueDays > 0 -> "En mora"
                row.dueDate.take(10) == calculatedAt -> "Vence hoy"
                else -> "Al día"
            }
            appendCsvLine(listOf(
                calculatedAt, row.customerName, row.sourceType, row.saleId, row.saleDate,
                row.dueDate ?: "", amount(row.totalCents), amount(row.paidCents),
                amount(row.balanceCents), row.overdueDays.toString(), status
            ).mapIndexed { index, value ->
                if (index in 0..5 || index == 10) csvTextCell(value) else csvCell(value)
            }.joinToString(","))
        }
    }
}

/** Replaces the neutral ledger marker with the selected business currency for readable details. */
fun currencyDetails(details: String, currencyCode: String): String =
    details.replace("¤", if (currencyCode == "USD") "US$" else "RD$")

/** CSV export for supplier payables, with the selected business currency in its monetary columns. */
fun payablesAgingCsv(rows: List<PayableAgingRow>, calculatedAt: String, currencyCode: String = "DOP"): String {
    fun amount(cents: Long): String = BigDecimal.valueOf(cents, 2).toPlainString()
    return buildString {
        appendCsvLine("Fecha de cálculo,Proveedor,Tipo,Referencia,Fecha,Vencimiento,Total (${currencyCode}),Abonado neto (${currencyCode}),Saldo pendiente (${currencyCode}),Días de atraso,Estado")
        rows.forEach { row ->
            val status = when {
                row.dueDate == null -> "Sin fecha de vencimiento"
                row.overdueDays > 0 -> "Vencido"
                row.dueDate.take(10) == calculatedAt -> "Vence hoy"
                else -> "Al día"
            }
            appendCsvLine(listOf(
                calculatedAt, row.supplierName, row.sourceType, row.purchaseId,
                row.purchaseDate.take(10), row.dueDate?.take(10) ?: "",
                amount(row.totalCents), amount(row.paidCents), amount(row.balanceCents),
                row.overdueDays.toString(), status
            ).mapIndexed { index, value ->
                if (index in 0..5 || index >= 9) csvTextCell(value) else csvCell(value)
            }.joinToString(","))
        }
    }
}

/** Writes one bounded page of transaction-level report details as RFC-4180 CSV. */
fun reportTransactionsCsv(rows: List<ReportTransactionRow>, includeHeader: Boolean = true, currencyCode: String = "DOP"): String {
    fun amount(cents: Long): String = BigDecimal.valueOf(cents, 2).toPlainString()
    return buildString {
        if (includeHeader) {
            append("\r\n")
            appendCsvLine("Detalle de operaciones")
            appendCsvLine("Fecha,Tipo,Referencia,Cliente o proveedor,Detalle,Importe (${currencyCode}),Impacto en caja (${currencyCode}),Saldo o ajuste de saldo (${currencyCode}),Estado")
        }
        rows.forEach { row ->
            appendCsvLine(
                listOf(
                    row.occurredAt,
                    row.operationType,
                    row.referenceId,
                    row.counterparty,
                    currencyDetails(row.details, currencyCode),
                    amount(row.amountCents),
                    amount(row.cashImpactCents),
                    amount(row.balanceImpactCents),
                    row.status
                ).mapIndexed { index, value ->
                    if (index in 0..4 || index == 8) csvTextCell(value) else csvCell(value)
                }.joinToString(",")
            )
        }
    }
}

/** Prevents spreadsheet formula execution from untrusted text while preserving numeric CSV cells. */
private fun csvTextCell(value: String): String {
    val firstMeaningful = value.firstOrNull { it != '\uFEFF' && !it.isWhitespace() }
    val safeValue = if (firstMeaningful in setOf('=', '+', '-', '@')) "'$value" else value
    return csvCell(safeValue)
}

private fun csvCell(value: String): String = "\"" + value.replace("\"", "\"\"") + "\""


/** Wraps PDF text to a measured width, including unbroken identifiers and long words. */
fun wrapPdfReportText(
    value: String,
    maxWidth: Float,
    measureText: (String) -> Float
): List<String> {
    if (value.isEmpty()) return emptyList()
    require(maxWidth > 0f) { "El ancho disponible debe ser mayor que cero." }
    val result = mutableListOf<String>()
    value.split('\n').forEach { paragraph ->
        var line = ""
        paragraph.split(Regex("\\s+")).filter { it.isNotEmpty() }.forEach { word ->
            val candidate = if (line.isEmpty()) word else "$line $word"
            if (measureText(candidate) <= maxWidth) {
                line = candidate
            } else {
                if (line.isNotEmpty()) {
                    result += line
                    line = ""
                }
                var fragment = ""
                word.forEach { character ->
                    val next = fragment + character
                    if (fragment.isNotEmpty() && measureText(next) > maxWidth) {
                        result += fragment
                        fragment = character.toString()
                    } else {
                        fragment = next
                    }
                }
                line = fragment
            }
        }
        if (line.isNotEmpty()) result += line
        if (paragraph.isEmpty()) result += ""
    }
    return result
}
